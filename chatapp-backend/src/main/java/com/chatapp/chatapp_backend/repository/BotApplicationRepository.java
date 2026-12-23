package com.chatapp.chatapp_backend.repository;

import com.chatapp.chatapp_backend.entity.BotApplication;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.*;

public interface BotApplicationRepository extends JpaRepository<BotApplication, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from BotApplication b where b.id = :id")
    Optional<BotApplication> locked(@Param("id") String id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from BotApplication b where b.tokenHash = :hash")
    Optional<BotApplication> lockedByHash(@Param("hash") String hash);
}
