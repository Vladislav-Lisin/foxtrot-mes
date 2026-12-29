package com.foxtrot.messenger.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foxtrot.messenger.dto.request.SendMessageRequest;
import com.foxtrot.messenger.repository.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class PrivateMessages {
    public static final String PREFIX = "ft1:";
    private final PrivateIdentityRepository identities;
    private final ChatMemberRepository members;
    private final UserRepository users;
    private final ObjectMapper json;

    public PrivateMessages(PrivateIdentityRepository identities, ChatMemberRepository members,
                           UserRepository users, ObjectMapper json) {
        this.identities = identities;
        this.members = members;
        this.users = users;
        this.json = json;
    }

    public record Identity(String publicKey, String backup) {}
    public record Member(UUID id, String name, String publicKey, boolean active) {}

    public Identity get(UUID userId) {
        return identities.findById(userId).map(i -> new Identity(i.getPublicKey(), i.getBackup())).orElse(null);
    }

    @Transactional
    public void register(UUID userId, Identity identity) {
        if (identity == null || decode(identity.publicKey()).length != 65 || !validBackup(identity.backup())) {
            throw new IllegalArgumentException("Некорректный ключ");
        }
        if (identities.insert(userId, identity.publicKey(), identity.backup()) != 1) {
            throw new IllegalArgumentException("Ключ уже создан. Восстановите его на устройстве.");
        }
    }

    private boolean validBackup(String backup) {
        return backup != null && (backup.startsWith("v2:") ? decode(backup.substring(3)).length == 120 : decode(backup).length == 60);
    }

    @Transactional
    public void upgrade(UUID userId, Identity identity) {
        if (identity == null || !validBackup(identity.backup()) || !identity.backup().startsWith("v2:")
                || identities.upgrade(userId, identity.publicKey(), identity.backup()) != 1) {
            throw new IllegalArgumentException("Копия ключа уже обновлена");
        }
    }

    public List<Member> roster(UUID chatId, UUID viewer) {
        if (!members.existsByChatIdAndUserId(chatId, viewer)) throw new AccessDeniedException("Нет доступа к чату");
        var ids = activeIds(chatId);
        var all = members.findByChatId(chatId).stream().map(m -> m.getUserId()).distinct().toList();
        return membersOf(all).stream().map(m -> new Member(m.id(), m.name(), m.publicKey(), ids.contains(m.id()))).toList();
    }

    public List<Member> membersOf(Collection<UUID> ids) {
        var keys = new HashMap<UUID, String>();
        identities.findAllById(ids).forEach(i -> keys.put(i.getUserId(), i.getPublicKey()));
        return users.findAllById(ids).stream().map(u -> new Member(u.getId(), u.getUsername(), keys.get(u.getId()), true)).toList();
    }

    private Set<UUID> activeIds(UUID chatId) {
        var ids = new HashSet<UUID>();
        for (var member : members.findByChatId(chatId)) {
            if (member.getLeftAt() == null) ids.add(member.getUserId());
        }
        return ids;
    }

    private static byte[] decode(String value) {
        if (value == null || value.length() > 1000000) throw new IllegalArgumentException("Неверный формат");
        return Base64.getDecoder().decode(value);
    }

    public void validate(UUID chatId, UUID sender, SendMessageRequest request) {
        if (request.getQuoteText() != null || request.getReplyToId() != null
                || request.getAttachmentUrl() != null && !request.getAttachmentUrl().endsWith(".enc")) {
            throw new IllegalArgumentException("Цитаты, пересылки и файлы должны быть зашифрованы");
        }
        validate(chatId, sender, request.getContent());
    }

    public void validate(UUID chatId, UUID sender, String content) {
        if (content == null || !content.startsWith(PREFIX) || content.length() > 1000000) {
            throw new IllegalArgumentException("Требуется сквозное шифрование");
        }
        try {
            JsonNode object = json.readTree(content.substring(PREFIX.length()));
            if (!object.isObject() || object.size() != 3 || decode(object.path("iv").asText()).length != 12
                    || decode(object.path("data").asText()).length < 16 || !object.path("keys").isObject()) {
                throw new IllegalArgumentException("Неверный формат сообщения");
            }
            var expected = activeIds(chatId);
            if (!expected.contains(sender)) throw new AccessDeniedException("Нет доступа к чату");
            var fields = object.get("keys").fields();
            while (fields.hasNext()) {
                var field = fields.next();
                if (!expected.remove(UUID.fromString(field.getKey())) || decode(field.getValue().asText()).length != 113) {
                    throw new IllegalArgumentException("Неверный ключ получателя");
                }
            }
            if (!expected.isEmpty()) throw new IllegalArgumentException("Состав чата изменился. Повторите отправку.");
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException("Неверный формат сообщения");
        }
    }
}
