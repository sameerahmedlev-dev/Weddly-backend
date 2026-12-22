package com.weddly.notification.service;

import com.weddly.common.ApiException;
import com.weddly.notification.entity.DeviceTokenEntity;
import com.weddly.notification.entity.NotificationEntity;
import com.weddly.notification.repository.DeviceTokenRepository;
import com.weddly.notification.repository.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final DeviceTokenRepository deviceTokenRepository;

    public NotificationService(
            NotificationRepository notificationRepository,
            DeviceTokenRepository deviceTokenRepository
    ) {
        this.notificationRepository = notificationRepository;
        this.deviceTokenRepository = deviceTokenRepository;
    }

    @Transactional(readOnly = true)
    public List<NotificationEntity> listForUser(UUID userId) {
        return notificationRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    @Transactional
    public void sendDeduplicated(
            UUID userId,
            UUID eventId,
            String title,
            String body,
            String type,
            String targetRoute,
            String dedupKey
    ) {
        if (dedupKey != null && notificationRepository.findByDedupKey(dedupKey).isPresent()) {
            return;
        }
        NotificationEntity entity = new NotificationEntity();
        entity.setUserId(userId);
        entity.setEventId(eventId);
        entity.setTitle(title);
        entity.setBody(body);
        entity.setType(type);
        entity.setTargetRoute(targetRoute);
        entity.setDedupKey(dedupKey);
        notificationRepository.save(entity);
    }

    @Transactional
    public void markRead(UUID userId, UUID notificationId) {
        NotificationEntity entity = notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> ApiException.notFound("Notification not found."));
        entity.setRead(true);
        notificationRepository.save(entity);
    }

    @Transactional
    public void markAllRead(UUID userId) {
        List<NotificationEntity> list = notificationRepository.findByUserIdOrderByCreatedAtDesc(userId);
        for (NotificationEntity n : list) {
            if (!n.isRead()) {
                n.setRead(true);
            }
        }
        notificationRepository.saveAll(list);
    }

    @Transactional
    public void registerDeviceToken(UUID userId, String fcmToken, DeviceTokenEntity.Platform platform) {
        DeviceTokenEntity token = deviceTokenRepository.findByFcmToken(fcmToken)
                .orElseGet(DeviceTokenEntity::new);
        token.setUserId(userId);
        token.setFcmToken(fcmToken);
        token.setPlatform(platform);
        deviceTokenRepository.save(token);
    }
}
