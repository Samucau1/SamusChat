package com.chatapp.chatapp_backend;
import com.chatapp.chatapp_backend.service.*;
import com.chatapp.chatapp_backend.security.PublicIdentityService;
import com.chatapp.chatapp_backend.repository.*;
import com.chatapp.chatapp_backend.dto.ServerRequest;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
class WorkPilotPolicyTests {
    @Test void onlyConfiguredPublicIdentityCanCreatePilotEvenWhenEnvironmentEnablesPilots() {
        var identities=mock(PublicIdentityService.class);
        var service=new WorkSpaceService(mock(ServerService.class),mock(ServerRepository.class),mock(UserRepository.class),identities);
        ReflectionTestUtils.setField(service,"testTeamsEnabled",true);
        ReflectionTestUtils.setField(service,"testTeamOwners","usr_3_owner");
        when(identities.publicId("owner@test")).thenReturn("usr_3_owner");
        when(identities.publicId("other@test")).thenReturn("usr_4_other");
        assertThat(service.enabledFor("owner@test")).isTrue();assertThat(service.enabledFor("other@test")).isFalse();
        assertThatThrownBy(()->service.createTestTeam("other@test",new ServerRequest())).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        ReflectionTestUtils.setField(service,"testTeamOwners","");assertThat(service.enabledFor("owner@test")).isFalse();
    }
}
