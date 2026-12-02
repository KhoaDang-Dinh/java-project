package com.example.taskapi.realtime;

import com.example.taskapi.task.TaskCreated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
class TaskKafkaPublisher {

    private static final Logger LOGGER = LoggerFactory.getLogger(TaskKafkaPublisher.class);

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;
    private final String topic;

    TaskKafkaPublisher(KafkaTemplate<String, String> kafka, ObjectMapper json,
                       @Value("${app.kafka.task-created-topic}") String topic) {
        this.kafka = kafka;
        this.json = json;
        this.topic = topic;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(TaskCreated event) {
        String key = Long.toString(event.task().id());
        try {
            kafka.send(topic, key, json.writeValueAsString(event.task()))
                    .whenComplete((result, failure) -> {
                        if (failure != null) {
                            LOGGER.error("Kafka publish failed for task {}", key, failure);
                        }
                    });
        } catch (JacksonException | org.springframework.kafka.KafkaException
                 | org.apache.kafka.common.KafkaException failure) {
            LOGGER.error("Could not submit Kafka event for task {}", key, failure);
        }
    }
}
