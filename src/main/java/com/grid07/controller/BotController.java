package com.grid07.controller;

import com.grid07.entity.Bot;
import com.grid07.service.BotService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/bots")
@RequiredArgsConstructor
public class BotController {

    private final BotService botService;

    @PostMapping
    public ResponseEntity<Bot> createBot(@RequestBody Map<String, String> body) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(botService.createBot(body.get("name"), body.get("personaDescription")));
    }

    @GetMapping
    public ResponseEntity<List<Bot>> getAll() {
        return ResponseEntity.ok(botService.getAllBots());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Bot> getOne(@PathVariable Long id) {
        return ResponseEntity.ok(botService.getBot(id));
    }
}
