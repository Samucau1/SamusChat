package com.chatapp.chatapp_backend;
import com.chatapp.chatapp_backend.dto.ServerRequest;
import com.chatapp.chatapp_backend.service.WorkSpaceService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import static org.assertj.core.api.Assertions.*;
@SpringBootTest
class WorkSpacesDisabledTests {
    @Autowired WorkSpaceService service;
    @Test void testEntitlementsAreNotPubliclySelfGrantedByDefault() {
        assertThat(service.enabled()).isFalse();
        assertThatThrownBy(()->service.createTestTeam("someone@example.test",new ServerRequest())).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }
}
