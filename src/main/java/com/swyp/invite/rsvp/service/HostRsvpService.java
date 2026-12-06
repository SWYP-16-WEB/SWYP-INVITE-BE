package com.swyp.invite.rsvp.service;

import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.event.service.EventTimePolicy;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.HostCodeVerifier;
import com.swyp.invite.rsvp.dto.RsvpSummaryResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class HostRsvpService {

    private final EventRepository eventRepository;
    private final HostCodeVerifier hostCodeVerifier;
    private final EventTimePolicy eventTimePolicy;
    private final RsvpService rsvpService;

    @Transactional(readOnly = true)
    public RsvpSummaryResponse getRsvps(String hostCode) {
        Event event = eventRepository
                .findByHostCodeHash(hostCodeVerifier.hash(hostCode))
                .filter(found -> found.getHostUser() == null)
                .orElseThrow(() -> new ApiException(ErrorCode.HOST_CODE_INVALID));
        if (eventTimePolicy.evaluate(event).expired()) {
            throw new ApiException(ErrorCode.EVENT_EXPIRED);
        }
        return rsvpService.summary(event);
    }
}
