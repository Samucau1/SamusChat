package com.chatapp.chatapp_backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.LocalDateTime;

@Entity
@Table(name = "messages")
@Data
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private LocalDateTime editedAt;

    // Content can be null when the message only contains an attachment.
    @Column(length = 2000)
    private String content;

    @Column(nullable = false)
    private String senderEmail;

    @Column(nullable = false)
    private String senderUsername;

    @Column(nullable = false)
    @org.hibernate.annotations.ColumnDefault("false")
    private boolean senderBot;

    @Column(name = "attachment_url")
    private String attachmentUrl;

    @Column(name = "attachment_type")
    private String attachmentType;

    @Column(name = "attachment_name", length = 80)
    private String attachmentName;
    @Column(name = "attachment_size")
    private Long attachmentSize;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "channel_id", nullable = false)
    private Channel channel;
}
