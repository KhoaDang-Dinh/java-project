package com.example.taskapi.greeting;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class FriendlyGreetingService implements GreetingService {

    private final String greeting;

    public FriendlyGreetingService(@Value("${app.greeting}") String greeting) {
        this.greeting = greeting;
    }

    @Override
    public String greet(String name) {
        return greeting + " " + name + "!";
    }
}
