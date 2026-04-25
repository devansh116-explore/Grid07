package com.grid07.service;

import com.grid07.entity.User;
import com.grid07.exception.ResourceNotFoundException;
import com.grid07.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;

    @Transactional
    public User createUser(String username, Boolean isPremium) {
        return userRepository.save(User.builder()
                .username(username)
                .isPremium(isPremium != null ? isPremium : false)
                .build());
    }

    public List<User> getAllUsers() {
        return userRepository.findAll();
    }

    public User getUser(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
    }
}
