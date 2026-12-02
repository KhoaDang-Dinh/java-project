package com.example.taskapi.realtime;

import com.example.taskapi.task.TaskView;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
public class TaskEventsController {

    private final Set<SseEmitter> subscribers = ConcurrentHashMap.newKeySet();

    @GetMapping(value = "/events/tasks", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter subscribe() throws IOException {
        SseEmitter stream = new SseEmitter(60_000L);
        stream.onCompletion(() -> subscribers.remove(stream));
        stream.onTimeout(() -> subscribers.remove(stream));
        stream.onError(error -> subscribers.remove(stream));
        stream.send(SseEmitter.event().name("ready").data("connected"));
        subscribers.add(stream);
        return stream;
    }

    public void broadcastTaskCreated(TaskView task) {
        for (SseEmitter stream : subscribers) {
            try {
                stream.send(SseEmitter.event().name("task-created")
                        .data(task, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException disconnected) {
                subscribers.remove(stream);
            }
        }
    }
}
