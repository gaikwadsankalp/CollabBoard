package com.collabboard.security;

import com.collabboard.entity.Role;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static com.collabboard.security.Permissions.Action.*;
import static com.collabboard.entity.Role.*;
import static org.assertj.core.api.Assertions.assertThat;

class PermissionsTest {
    @ParameterizedTest @EnumSource(Role.class)
    void everyMatrixRowAndOwnershipCondition(Role role) {
        for (var action : new Permissions.Action[]{VIEW, CREATE_TASK, COMMENT}) check(role, action, null, false, false, true);
        for (var action : new Permissions.Action[]{RENAME, DELETE_ORG, TRANSFER, CHANGE_ROLE})
            check(role, action, null, false, false, role == OWNER);
        for (var action : new Permissions.Action[]{REVOKE, PROJECT_WRITE}) check(role, action, null, false, false, role != MEMBER);
        for (Role target : Role.values()) {
            check(role, INVITE, target, false, false, role == OWNER && target != OWNER || role == ADMIN && target == MEMBER);
            check(role, REMOVE, target, false, false, target != OWNER && (role == OWNER || role == ADMIN && target == MEMBER));
        }
        check(role, REMOVE, role, true, false, role != OWNER);
        for (boolean creator : new boolean[]{false, true}) {
            for (boolean assigned : new boolean[]{false, true}) {
                for (var action : new Permissions.Action[]{EDIT_TASK, ASSIGN_TASK, MOVE_TASK})
                    check(role, action, null, creator, assigned, role != MEMBER || creator || assigned);
                check(role, DELETE_TASK, null, creator, assigned, role != MEMBER || creator);
                check(role, DELETE_COMMENT, null, creator, assigned, role != MEMBER || creator);
            }
        }
    }

    private void check(Role role, Permissions.Action action, Role target, boolean self, boolean assigned, boolean expected) {
        assertThat(Permissions.allows(role, action, target, self, assigned))
                .as("%s %s target=%s self=%s assigned=%s", role, action, target, self, assigned).isEqualTo(expected);
    }
}
