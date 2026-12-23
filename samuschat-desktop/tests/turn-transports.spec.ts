import { test, expect } from '@playwright/test';
import { createHmac } from 'node:crypto';

// Opt-in relay test. Endpoints/credentials come from the environment, never the report.
const urls = (process.env.TURN_TEST_URLS ?? '').split(',').filter(Boolean);
const scenarios = urls.map(url => ({urls:[url], expected:url.startsWith('turns:')?'tls':url.includes('transport=tcp')?'tcp':'udp'}));
if (process.env.TURN_TEST_BLOCKED_UDP_URL && urls.find(url=>url.includes('transport=tcp')&&url.startsWith('turn:')))
  scenarios.push({urls:[process.env.TURN_TEST_BLOCKED_UDP_URL,urls.find(url=>url.includes('transport=tcp')&&url.startsWith('turn:'))!],expected:'tcp'});
for (const [index, scenario] of scenarios.entries()) test(`TURN transport ${index + 1}`, async ({ page }, testInfo) => {
  test.setTimeout(150000);
  const username = process.env.TURN_TEST_USERNAME || `${Math.floor(Date.now() / 1000) + 600}:validation`;
  const credential = process.env.TURN_TEST_SECRET
    ? createHmac('sha1', process.env.TURN_TEST_SECRET).update(username).digest('base64') : process.env.TURN_TEST_CREDENTIAL;
  expect(credential, 'Provide TURN test credentials').toBeTruthy();
  await page.goto('/');
  const result = await page.evaluate(async ({urls, username, credential}) => {
    const config: RTCConfiguration = {iceTransportPolicy: 'relay', iceServers: [{urls, username, credential}]};
    const a = new RTCPeerConnection(config), b = new RTCPeerConnection(config);
    const iceErrors: {code:number;reason:string}[] = [];
    for (const pc of [a,b]) pc.onicecandidateerror = event => iceErrors.push({code:event.errorCode,reason:event.errorText});
    const audio = new AudioContext();
    const source = audio.createOscillator(), dest = audio.createMediaStreamDestination();
    source.connect(dest); source.start(); await audio.resume();
    for (const pc of [a,b]) pc.addTrack(dest.stream.getAudioTracks()[0],dest.stream);
    const received: number[] = [];
    const channel = a.createDataChannel('relay-test');
    b.ondatachannel = event => { event.channel.onmessage = message => received.push(Number(message.data)); };
    async function gathered(pc: RTCPeerConnection) {
      if (pc.iceGatheringState === 'complete') return;
      await new Promise<void>((resolve,reject) => {
        const timer = setTimeout(() => {
          if (/^a=candidate:.* typ relay/m.test(pc.localDescription?.sdp ?? '')) resolve();
          else reject(Error('ICE gathering timed out without a relay candidate: '+JSON.stringify(iceErrors)));
        },40000);
        pc.onicegatheringstatechange = () => { if(pc.iceGatheringState === 'complete') { clearTimeout(timer); resolve(); } };
      });
    }
    try {
      await a.setLocalDescription(await a.createOffer()); await gathered(a);
      await b.setRemoteDescription(a.localDescription!);
      await b.setLocalDescription(await b.createAnswer()); await gathered(b);
      await a.setRemoteDescription(b.localDescription!);
      const until = Date.now()+25000;
      while(channel.readyState !== 'open' && Date.now()<until) await new Promise(r=>setTimeout(r,50));
      if(channel.readyState!=='open') throw Error('Relay data channel did not open');
      for(let i=0;i<100;i++) channel.send(String(i));
      await new Promise(r=>setTimeout(r,3000));
      const summaries=[];
      for(const pc of [a,b]) {
        const report=await pc.getStats();
        const transport=[...report.values()].find(s=>s.type==='transport'&&s.selectedCandidatePairId);
        const pair=report.get(transport?.selectedCandidatePairId);
        const local=report.get(pair?.localCandidateId);
        const inbound=[...report.values()].filter(s=>s.type==='inbound-rtp'&&s.kind==='audio');
        summaries.push({route:local?.candidateType,relayProtocol:local?.relayProtocol,
          rttMs:(pair?.currentRoundTripTime??0)*1000,packets:inbound.reduce((n,s)=>n+(s.packetsReceived??0),0)});
      }
      return {received, summaries};
    } finally { a.close();b.close();source.stop();await audio.close(); }
  },{urls:scenario.urls,username,credential:credential!});
  expect(result.received).toEqual(Array.from({length:100},(_,i)=>i));
  for(const side of result.summaries) { expect(side.route).toBe('relay'); expect(side.packets).toBeGreaterThan(0); }
  const expected=scenario.expected;
  for(const side of result.summaries) expect(side.relayProtocol).toBe(expected);
  await testInfo.attach('relay-quality', {body:JSON.stringify({transport:expected,...result}), contentType:'application/json'});
});
test('TURN probe requires explicit endpoints', async () => { test.skip(urls.length>0); expect(urls).toHaveLength(0); });
