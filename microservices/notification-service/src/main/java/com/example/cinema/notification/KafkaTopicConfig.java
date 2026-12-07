package com.example.cinema.notification;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * The reader declares the SAME topic as the sender (same name, same number of partitions).
 * Why: if the reader starts first and the topic does not exist, the broker may create it with
 * the wrong number of partitions, and a running reader notices new partitions only after 5 minutes
 * (found while testing). Creating a topic that already exists with the same settings does nothing.
 */
@Configuration
public class KafkaTopicConfig {

    @Bean
    NewTopic bookingEventsTopic(@Value("${notification.topic}") String name,
                                @Value("${notification.partitions}") int partitions) {
        return TopicBuilder.name(name).partitions(partitions).replicas(1).build();
    }
}
