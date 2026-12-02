package com.example.taskapi.realtime;

import com.example.taskapi.task.TaskView;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
class TaskKafkaConsumer {

    private final ObjectMapper json;
    private final TaskEventsController events;

    TaskKafkaConsumer(ObjectMapper json, TaskEventsController events) {
        this.json = json;
        this.events = events;
    }

    @KafkaListener(topics = "${app.kafka.task-created-topic}")
    public void receive(String message) {
        events.broadcastTaskCreated(json.readValue(message, TaskView.class));
    }
}
