package com.collabboard.dto.response;

import org.springframework.data.domain.Page;
import java.util.List;

public record PageView<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    public static <T> PageView<T> from(Page<T> result) {
        return new PageView<>(result.getContent(), result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }
}
