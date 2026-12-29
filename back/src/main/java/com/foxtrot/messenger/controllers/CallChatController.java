package com.foxtrot.messenger.controllers;
import com.foxtrot.messenger.entity.CallMessage;
import com.foxtrot.messenger.repository.CallMessageRepository;
import com.foxtrot.messenger.repository.CallParticipantRepository;
import com.foxtrot.messenger.security.UserPrincipal;
import com.foxtrot.messenger.services.CallService;
import com.foxtrot.messenger.services.FileStorageService;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.*;

@RestController @RequestMapping("/calls/{callId}/messages")
public class CallChatController {
    private final CallMessageRepository messages;
    private final CallParticipantRepository participants;
    private final CallService calls;
    private final FileStorageService files;
    public CallChatController(CallMessageRepository messages, CallParticipantRepository participants, CallService calls, FileStorageService files) { this.messages=messages; this.participants=participants; this.calls=calls; this.files=files; }
    private void require(UUID callId, UserPrincipal user) {
        calls.getCall(callId, user.getId());
        calls.assertCommunityCallAccess(callId, user.getId());
        if (!participants.existsByCallIdAndUserIdAndLeftAtIsNull(callId,user.getId())) throw new AccessDeniedException("Вы не в конференции");
    }
    @GetMapping public List<CallMessage> list(@PathVariable UUID callId, @AuthenticationPrincipal UserPrincipal user) {
        require(callId,user); var result=new ArrayList<>(messages.findByCallIdOrderByCreatedAtDesc(callId,PageRequest.of(0,100))); Collections.reverse(result); return result;
    }
    public record Send(String content) {}
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public CallMessage send(@PathVariable UUID callId, @AuthenticationPrincipal UserPrincipal user, @RequestBody Send request) {
        require(callId,user); if(request.content()==null || request.content().isBlank() || request.content().length()>4000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        CallMessage message=create(callId,user,request.content()); return messages.save(message);
    }
    @PostMapping(value="/attachment",consumes="multipart/form-data") @ResponseStatus(HttpStatus.CREATED)
    public CallMessage attachment(@PathVariable UUID callId,@AuthenticationPrincipal UserPrincipal user,@RequestParam("file") MultipartFile file,@RequestParam(defaultValue="") String content) {
        require(callId,user); if(content.length()>4000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var stored=files.storeAttachment(file); CallMessage message=create(callId,user,content);
        message.setAttachmentUrl(stored.url()); message.setAttachmentType(stored.type()); message.setAttachmentName(file.getOriginalFilename()); return messages.save(message);
    }
    @PostMapping(value = "/voice", consumes = {"audio/webm", "audio/ogg", "audio/mp4"})
    @ResponseStatus(HttpStatus.CREATED)
    public CallMessage sendVoice(@PathVariable UUID callId, @AuthenticationPrincipal UserPrincipal user,
            jakarta.servlet.http.HttpServletRequest request) throws java.io.IOException {
        require(callId, user);
        var stored = files.storeVoice(request);
        CallMessage message = create(callId, user, "");
        message.setAttachmentUrl(stored.url());
        message.setAttachmentType(stored.type());
        try {
            return messages.save(message);
        } catch (RuntimeException e) {
            files.deleteAttachments(List.of(stored.url()));
            throw e;
        }
    }

    private CallMessage create(UUID callId,UserPrincipal user,String content) { CallMessage message=new CallMessage(); message.setCallId(callId); message.setSenderId(user.getId()); message.setContent(content.trim()); message.setCreatedAt(Instant.now()); return message; }
}
