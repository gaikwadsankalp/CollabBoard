package com.collabboard.dto.request;

import com.collabboard.exception.AuthProblem;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import java.util.Set;

public record PageOptions(int page, int size, String sort) {
    public Pageable validated(Set<String> allowed) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE)
            throw invalid("Invalid page or size.");
        String[] parts = sort.split(",", -1);
        if (parts.length != 2 || !allowed.contains(parts[0]) || !Set.of("asc","desc").contains(parts[1]))
            throw invalid("Unsupported sort field or direction.");
        var order = Sort.by(Sort.Direction.fromString(parts[1]), parts[0]).and(Sort.by("id"));
        return PageRequest.of(page, size, order);
    }

    public static AuthProblem invalid(String detail) { return new AuthProblem(HttpStatus.BAD_REQUEST, "VALIDATION", detail); }
}
