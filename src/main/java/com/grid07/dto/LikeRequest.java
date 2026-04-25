package com.grid07.dto;

import jakarta.validation.constraints.NotNull;

public class LikeRequest {
    @NotNull(message = "userId is required")
    public Long userId;
}
