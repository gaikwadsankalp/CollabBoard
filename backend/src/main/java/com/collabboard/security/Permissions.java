package com.collabboard.security;

import com.collabboard.entity.Role;
import static com.collabboard.entity.Role.*;

public final class Permissions {
    private Permissions() {}
    public enum Action { VIEW, RENAME, DELETE_ORG, TRANSFER, CHANGE_ROLE, INVITE, REVOKE,
        REMOVE, PROJECT_WRITE, CREATE_TASK, EDIT_TASK, MOVE_TASK, DELETE_TASK, ASSIGN_TASK, COMMENT, DELETE_COMMENT }

    /** For member actions target is the current/requested role. For content, self means creator/author. */
    public static boolean allows(Role caller, Action action, Role target, boolean self, boolean assigned) {
        return switch (action) {
            case VIEW, CREATE_TASK, COMMENT -> true;
            case RENAME, DELETE_ORG, TRANSFER, CHANGE_ROLE -> caller == OWNER;
            case INVITE -> target == MEMBER && caller != MEMBER || target == ADMIN && caller == OWNER;
            case REVOKE, PROJECT_WRITE -> caller != MEMBER;
            case REMOVE -> target != OWNER && (self || caller == OWNER || caller == ADMIN && target == MEMBER);
            case EDIT_TASK, MOVE_TASK, ASSIGN_TASK -> caller != MEMBER || self || assigned;
            case DELETE_TASK, DELETE_COMMENT -> caller != MEMBER || self;
        };
    }
}
