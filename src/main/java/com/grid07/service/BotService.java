package com.grid07.service;

import com.grid07.entity.Bot;
import com.grid07.exception.ResourceNotFoundException;
import com.grid07.repository.BotRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class BotService {

    private final BotRepository botRepository;

    @Transactional
    public Bot createBot(String name, String personaDescription) {
        return botRepository.save(Bot.builder()
                .name(name)
                .personaDescription(personaDescription)
                .build());
    }

    public List<Bot> getAllBots() {
        return botRepository.findAll();
    }

    public Bot getBot(Long id) {
        return botRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Bot not found: " + id));
    }
}
