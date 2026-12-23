package com.chatapp.chatapp_backend.repository;

import com.chatapp.chatapp_backend.entity.Message;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MessageRepository extends JpaRepository<Message, Long> {
    java.util.Optional<Message> findFirstByChannelIdAndSenderEmailOrderByIdDesc(Long channelId,String senderEmail);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select m from Message m where m.id = :id")
    java.util.Optional<Message> lockForEdit(@org.springframework.data.repository.query.Param("id") Long id);


    // Busca mensagens de um canal com paginação
    // Pageable permite controlar quantas mensagens retornar por vez
    Page<Message> findByChannelIdOrderByCreatedAtDesc(Long channelId, Pageable pageable);
    java.util.List<Message> findByChannelIdAndIdGreaterThanOrderByIdAsc(Long channelId, Long afterId, Pageable pageable);

    java.util.Optional<Message> findFirstByAttachmentName(String name);
    long countBySenderEmailAndAttachmentUrlIsNotNull(String email);
    @org.springframework.data.jpa.repository.Query("select coalesce(sum(m.attachmentSize), 0) from Message m where m.senderEmail = :email")
    long attachmentBytes(@org.springframework.data.repository.query.Param("email") String email);
}
