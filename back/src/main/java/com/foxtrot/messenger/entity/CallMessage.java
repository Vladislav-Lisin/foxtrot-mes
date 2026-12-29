package com.foxtrot.messenger.entity;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="call_messages", indexes=@jakarta.persistence.Index(name="idx_call_messages_file", columnList="attachment_url"))
public class CallMessage {
    @Id @GeneratedValue private UUID id;
    @Column(nullable=false) private UUID callId;
    @Column(nullable=false) private UUID senderId;
    @Column(nullable=false, length=4000) private String content;
    @Column(nullable=false) private Instant createdAt;
    private String attachmentUrl;
    private String attachmentType;
    private String attachmentName;
    public UUID getId(){return id;} public UUID getCallId(){return callId;} public void setCallId(UUID v){callId=v;}
    public UUID getSenderId(){return senderId;} public void setSenderId(UUID v){senderId=v;}
    public String getContent(){return content;} public void setContent(String v){content=v;}
    public Instant getCreatedAt(){return createdAt;} public void setCreatedAt(Instant v){createdAt=v;}
    public String getAttachmentUrl(){return attachmentUrl;} public void setAttachmentUrl(String v){attachmentUrl=v;}
    public String getAttachmentType(){return attachmentType;} public void setAttachmentType(String v){attachmentType=v;}
    public String getAttachmentName(){return attachmentName;} public void setAttachmentName(String v){attachmentName=v;}
}
