package com.grid07.controller;

import com.grid07.entity.User;
import com.grid07.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @PostMapping
    public ResponseEntity<User> createUser(@RequestBody Map<String, Object> body) {
        String username = (String) body.get("username");
        Boolean isPremium = body.containsKey("isPremium") ? (Boolean) body.get("isPremium") : false;
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.createUser(username, isPremium));
    }

    @GetMapping
    public ResponseEntity<List<User>> getAll() {
        return ResponseEntity.ok(userService.getAllUsers());
    }

    @GetMapping("/{id}")
    public ResponseEntity<User> getOne(@PathVariable Long id) {
        return ResponseEntity.ok(userService.getUser(id));
    }
}
