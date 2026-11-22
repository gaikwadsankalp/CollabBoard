package com.collabboard.dto.request;

import com.collabboard.entity.*;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.UUID;

public record TaskCreate(@NotBlank @Size(max=200) String title, @Size(max=10000) String description,
                         TaskStatus status, Priority priority, UUID assigneeId, LocalDate dueDate) implements StrictRequest {}
