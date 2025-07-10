package com.exchange.market.websocket;

import com.exchange.market.service.MarketDataService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.socket.WebSocketSession;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WebSocket handler for streaming market data to clients.
 * Uses reactive WebFlux for high concurrency.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MarketWebSocketHandler {

    private final MarketDataService marketDataService;
    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, WebSocketSession> sessions = new ConcurrentHashMap<>();

    /**
     * Handles a WebSocket session with periodic ticker updates.
     */
    public Mono<Void> handleSession(WebSocketSession session) {
        String sessionId = session.getId();
        sessions.put(sessionId, session);

        Flux.interval(Duration.ofMillis(500))
                .flatMap(tick -> {
                    if (!session.isOpen()) {
                        sessions.remove(sessionId);
                        return Mono.empty();
                    }
                    try {
                        Map<String, Object> response = Map.of(
                                "stream", "!ticker@arr",
                                "data", marketDataService.getAllTickers()
                        );
                        String json = objectMapper.writeValueAsString(response);
                        return session.send(Mono.just(session.textMessage(json)));
                    } catch (Exception e) {
                        log.debug("Error building ticker message: {}", e.getMessage());
                        return Mono.empty();
                    }
                })
                .subscribe();

        return session.receive()
                .doFinally(signal -> sessions.remove(sessionId))
                .then();
    }
}
