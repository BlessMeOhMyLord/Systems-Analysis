package dev.foodready.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
class KafkaListenerConfig {
    private static final Logger log = LoggerFactory.getLogger(KafkaListenerConfig.class);

    @Bean
    DefaultErrorHandler kafkaErrors() {
        var handler = new DefaultErrorHandler((record, error) ->
                log.error("Rejected Kafka message topic={} partition={} offset={}",
                        record.topic(), record.partition(), record.offset(), error),
                new FixedBackOff(1000, FixedBackOff.UNLIMITED_ATTEMPTS));
        handler.addNotRetryableExceptions(IllegalArgumentException.class);
        return handler;
    }
}
