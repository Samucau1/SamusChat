import { test, expect } from '@playwright/test';
import { ApiRepository } from '../src/models/apiRepository';

test('429 suspends requests only for the affected bucket and honors Retry-After', async () => {
  const original = globalThis.fetch; let requests=0;
  globalThis.fetch = async () => { requests++; return new Response(JSON.stringify({success:false}),{status:429,headers:{'Retry-After':'60'}}); };
  try {
    const api=new ApiRepository('test-token');
    await expect(api.calls()).rejects.toMatchObject({status:429});
    await expect(api.calls()).rejects.toMatchObject({status:429});
    expect(requests).toBe(1);
    await expect(api.request('/api/servers')).rejects.toMatchObject({status:429});
    expect(requests).toBe(2);
  } finally { globalThis.fetch=original; }
});
test('history supports an incremental cursor without changing legacy pagination', async () => {
  const original=globalThis.fetch; const paths:string[]=[];
  globalThis.fetch=async input=>{paths.push(String(input));return new Response(JSON.stringify({success:true,data:[]}));};
  try {
    const api=new ApiRepository();
    await api.history({channelId:5},0,undefined,100);
    await api.history({contact:'usr_test'},2);
    expect(paths).toEqual(['/api/channels/5/messages?page=0&size=50&afterId=100','/api/direct-messages?contact=usr_test&page=2']);
  } finally {globalThis.fetch=original;}
});
