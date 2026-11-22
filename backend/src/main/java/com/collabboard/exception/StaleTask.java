package com.collabboard.exception;

import com.collabboard.dto.response.TaskView;
import org.springframework.http.HttpStatus;

public class StaleTask extends AuthProblem {
    public final TaskView currentTask;

    public StaleTask(TaskView currentTask) {
        super(HttpStatus.CONFLICT, "STALE_VERSION", "This task changed since you opened it.");
        this.currentTask = currentTask;
    }
}
