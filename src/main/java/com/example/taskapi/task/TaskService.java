package com.example.taskapi.task;

import java.util.List;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TaskService {

    private final TaskRepository tasks;
    private final ApplicationEventPublisher events;

    public TaskService(TaskRepository tasks, ApplicationEventPublisher events) {
        this.tasks = tasks;
        this.events = events;
    }

    public List<TaskView> list() {
        return tasks.findAll(Sort.by("id")).stream().map(Task::toView).toList();
    }

    @Cacheable(cacheNames = "taskById", key = "#p0")
    public TaskView get(long id) {
        return tasks.findById(id).map(Task::toView)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @Transactional
    public TaskView create(String title) {
        if (title == null || title.isBlank() || title.strip().length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Title must contain 1 to 255 characters");
        }

        TaskView task = tasks.save(new Task(title.strip())).toView();
        events.publishEvent(new TaskCreated(task));
        return task;
    }
}
