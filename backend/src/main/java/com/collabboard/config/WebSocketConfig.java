package com.collabboard.config;

import com.collabboard.websocket.LiveSessions;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.messaging.*;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.*;
import org.springframework.messaging.simp.config.*;
import org.springframework.web.socket.config.annotation.*;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
    private final LiveSessions sessions;
    private final AuthSettings settings;
    private final ObjectProvider<MessageChannel> outbound;

    public WebSocketConfig(LiveSessions sessions, AuthSettings settings,
                           @Qualifier("clientOutboundChannel") ObjectProvider<MessageChannel> outbound) {
        this.outbound = outbound;
        this.sessions = sessions;
        this.settings = settings;
    }
    @Override public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.setPreserveReceiveOrder(true);
        registry.addEndpoint("/ws").setAllowedOrigins(settings.origins().toArray(String[]::new)).withSockJS();
    }
    @Override public void configureMessageBroker(MessageBrokerRegistry broker) {
        broker.enableSimpleBroker("/topic", "/queue");
        broker.setUserDestinationPrefix("/user");
        broker.setApplicationDestinationPrefixes("/app");
        broker.setPreservePublishOrder(true);
    }
    @Override public void configureClientInboundChannel(ChannelRegistration channel) {
        channel.interceptors(sessions, new ExecutorChannelInterceptor() {
            // The simple broker has no native subscription receipts. Acknowledge only after it registered the subscription.
            @Override public void afterMessageHandled(Message<?> message, MessageChannel channel, MessageHandler handler, Exception error) {
                var frame = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (error != null || !(handler instanceof SimpleBrokerMessageHandler) || frame == null
                        || frame.getCommand() != StompCommand.SUBSCRIBE || frame.getReceipt() == null) return;
                var receipt = StompHeaderAccessor.create(StompCommand.RECEIPT);
                receipt.setSessionId(frame.getSessionId());
                receipt.setReceiptId(frame.getReceipt());
                outbound.getObject().send(MessageBuilder.createMessage(new byte[0], receipt.getMessageHeaders()));
            }
        });
    }
    @Override public void configureClientOutboundChannel(ChannelRegistration channel) { channel.interceptors(sessions.delivery); }
    @Override public void configureWebSocketTransport(WebSocketTransportRegistration transport) {
        transport.addDecoratorFactory(sessions::track);
        transport.setTimeToFirstMessage(10000);
    }
}
