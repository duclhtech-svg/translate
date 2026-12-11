package com.example.translator.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateRoomRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Pattern(regexp = "(?i)[a-z]{2,3}([_-][a-z]{2,4})?") String languageA,
        @NotBlank @Pattern(regexp = "(?i)[a-z]{2,3}([_-][a-z]{2,4})?") String languageB) {}
