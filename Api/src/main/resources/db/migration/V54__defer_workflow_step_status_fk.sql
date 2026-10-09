-- WorkflowStepEntity.statusId is a plain UUID column, not a JPA relation, so Hibernate doesn't know a
-- workflow step depends on its status and doesn't order the statements by it: ProjectEntity's
-- collections cascade in (alphabetical) property order - issueTypes before statuses - so a single
-- project save that adds a new status together with an issue type whose workflow uses it inserted the
-- workflow step first and failed on this FK (HTTP 500). Workflow steps are also deleted and re-inserted
-- with fresh ids on every save, so removing a status hit the same problem in reverse.
-- Checking the FK at commit instead of per statement keeps it enforced while making the statement
-- order within the transaction irrelevant.
ALTER TABLE project_issue_type_workflow_steps
    ALTER CONSTRAINT fk_workflow_steps_status DEFERRABLE INITIALLY DEFERRED;
