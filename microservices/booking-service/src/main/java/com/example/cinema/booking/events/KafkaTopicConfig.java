package com.example.cinema.booking.events;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** The owner of a topic (the sender) creates it at start-up if it does not exist. If Kafka is down, only a warning. */
@Configuration
public class KafkaTopicConfig {

    @Bean
    NewTopic bookingEventsTopic(@Value("${booking.events.topic}") String name,
                                @Value("${booking.events.partitions}") int partitions) {
        return TopicBuilder.name(name).partitions(partitions).replicas(1).build();
    }
}
