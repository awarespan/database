package com.sip.backend.config;

import com.sip.backend.service.MqttPublisher;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

@Component("mqtt")
public class MqttHealth implements HealthIndicator {
    private final ObjectProvider<MqttPublisher> publisher;

    public MqttHealth(ObjectProvider<MqttPublisher> publisher) {
        this.publisher = publisher;
    }

    @Override
    public Health health() {
        MqttPublisher mqtt = publisher.getIfAvailable();
        return mqtt == null || mqtt.isConnected() ? Health.up().build() : Health.down().build();
    }
}
