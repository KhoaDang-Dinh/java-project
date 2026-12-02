package com.example.taskapi.task;

import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tasks")
public class TaskController {

    private final TaskService tasks;

    public TaskController(TaskService tasks) {
        this.tasks = tasks;
    }

    @GetMapping
    public List<TaskView> list() {
        return tasks.list();
    }

    @GetMapping("/{id}")
    public TaskView get(@PathVariable("id") long id) {
        return tasks.get(id);
    }

    @PostMapping
    public ResponseEntity<TaskView> create(@RequestBody CreateTask request) {
        TaskView task = tasks.create(request.title());
        return ResponseEntity.created(URI.create("/api/tasks/" + task.id())).body(task);
    }

    public record CreateTask(String title) {}
}
