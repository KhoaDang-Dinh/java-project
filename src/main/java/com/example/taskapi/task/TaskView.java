package com.example.taskapi.task;

import java.io.Serializable;

public record TaskView(long id, String title, boolean done) implements Serializable {}
