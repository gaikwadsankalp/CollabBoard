-- ON DELETE SET NULL changes a task outside Hibernate when its assignee leaves.
CREATE FUNCTION version_task_unassignment() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.version := OLD.version + 1;
    NEW.updated_at := CURRENT_TIMESTAMP;
    RETURN NEW;
END;
$$;

CREATE TRIGGER version_task_unassignment
BEFORE UPDATE OF assigned_to ON tasks
FOR EACH ROW WHEN (OLD.assigned_to IS NOT NULL AND NEW.assigned_to IS NULL AND NEW.version = OLD.version)
EXECUTE FUNCTION version_task_unassignment();
