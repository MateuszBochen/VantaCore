# Domain event catalogue

Every state change in VantaCore raises a domain event (ADR-001). With `MESSAGING_ENABLED=true` each
event is written to the transactional outbox and published to the RabbitMQ **topic exchange
`vantacore.events`** — routing key = event `type` below. Consumers declare their own queue and bind
it, e.g. `ticket.#`, `*.deleted` or `#`.

Source of truth: the `<Module>ExternalEventMapper` classes in `<module>/infrastructure/event`.

## Envelope

Every message body is one JSON envelope (`content-type: application/json`, persistent delivery,
AMQP `message-id` = `eventId`, header `x-vantacore-sequence` = `sequence`):

```json
{
  "eventId": "uuid",
  "type": "ticket.status-changed",
  "version": 1,
  "occurredAt": "2026-10-20T20:16:31.123Z",
  "sequence": 4711,
  "aggregate": { "type": "ticket", "id": "uuid", "projectId": "uuid|null" },
  "actor": { "type": "USER | SYSTEM | AUTOMATION | IMPORT | INTEGRATION", "userId": "uuid|null" },
  "correlationId": "uuid",
  "causationId": "uuid|null",
  "payload": {
    "changedFields": ["statusId"],
    "before": { "statusId": "uuid" },
    "snapshot": { "...state after the change..." },
    "data": { "...event-specific facts..." }
  }
}
```

- **Delivery is at-least-once** — deduplicate by `eventId`. Messages are published in `sequence`
  order; with several API instances a consumer can still see them slightly out of order, so use
  `sequence` to ignore an update older than the one already applied.
- `snapshot` = the aggregate's state **after** the change (plain values). `changedFields`/`before`
  only where the change is known. `data` = facts that aren't aggregate state.
- `correlationId` is shared by everything one operation caused (one bulk action, one import job,
  a command and the commands its event handlers dispatched); `causationId` = the event whose
  handler caused this one (same thread only).
- `aggregate.projectId` is null for things that aren't project-scoped (users, roles, boards and
  sprints — a board can span projects).
- **Never in a payload:** passwords/hashes, access tokens, SSO client secrets, webhook/VCS secrets,
  import tokens, full webhook URLs (chat webhook URLs are credentials), document content.
- **Personal data is included** (e-mails, names, ticket/comment text) — restrict broker access and
  use TLS outside a private network.
- `version` changes only on a breaking payload change.

## Tickets — aggregate `ticket`

| Type | When | Payload |
|---|---|---|
| `ticket.created` | ticket created | `snapshot`: full ticket (key, project/sub-project, issue type, status, parent, title, description, priority, estimate, assignees, flags, tags, custom fields, related tickets, timestamps) |
| `ticket.changed` | any ticket save | `snapshot`: full ticket |
| `ticket.status-changed` | status changed | `changedFields: [statusId]`, `before.statusId`, `snapshot` |
| `ticket.custom-field-changed` | one custom field changed | `changedFields: [customFields.<id>]`, `data.fieldId`, `snapshot` |
| `ticket.users-mentioned` | new @mentions in the description | `snapshot`, `data.mentionedUserIds`, `data.mentionedByUserId` |
| `ticket.deleted` | ticket deleted | `data.key` |
| `ticket.rollup-recalculated` | derived values propagated up the hierarchy | `data.rollup` (`estimateAll` / `timeSpent` / `progress`), `data.affectedTicketIds`, `data.delta`, `data.progressByTicketId` |
| `ticket.test-cases-changed` | test case list saved | `snapshot.testCases`, `data.createdIds` / `changedIds` / `deletedIds` |
| `ticket.test-case-deleted` | one test case deleted | `data.testCaseId` |
| `ticket.done-at-synced` (aggregate `project`) | a status' done flag changed in settings | `data.becameDoneTicketIds`, `data.becameNotDoneTicketIds` |

## Comments — aggregate `comment`

| Type | Payload |
|---|---|
| `comment.added` | `snapshot`: id, ticketId, authorId, body, createdAt, changedAt |
| `comment.changed` | `snapshot` (same shape) |
| `comment.deleted` | `data.ticketId` |

## Worklog

| Type | Aggregate | Payload |
|---|---|---|
| `worklog.time-logged` | `ticket` | `data.deltaMinutes` (negative when time was removed) |
| `worklog.entry-changed` | `worklog-entry` | `snapshot`: id, ticketId, userId, minutes, date, note, createdAt |

## Projects — aggregate `project`

| Type | Payload |
|---|---|
| `project.created` | `snapshot`: name, prefix, startingNumber, estimateUnit, statuses, issueTypes (workflow, initial status, child types), automationRules, flags, customFieldDefinitions |
| `project.settings-changed` | `changedFields`: changed sections, `before`: their previous values, `snapshot` |
| `project.status-done-flag-changed` | `data.becameDoneStatusIds`, `data.becameNotDoneStatusIds` |

## Sprints (`sprint`), releases (`release`), boards (`board`)

| Type | Payload |
|---|---|
| `sprint.created` / `sprint.started` / `sprint.closed` / `sprint.estimate-recalculated` | `snapshot`: boardId, name, dates, status, ticketIds, started/closed by+at, closing report, initial/closing/actual estimate per unit |
| `sprint.changed` | `changedFields` (name/startDate/endDate/ticketIds), `before`, `snapshot`, `data.addedTicketIds` / `removedTicketIds` |
| `release.created` | `snapshot`: versionNumber, name, status, plannedReleaseDate, afterCarePeriod, ticketIds |
| `release.changed` | `changedFields`, `before`, `snapshot`, `data.addedTicketIds` / `removedTicketIds` |
| `release.ticket-assigned` | `data.ticketId` (automation: ticket put into the next planned release) |
| `board.created` | `snapshot`: name, projectIds, columns (statusIds), active-sprint rules |
| `board.changed` | `changedFields`, `before`, `snapshot` |

## Documentation, sub-projects, files

| Type | Aggregate | Payload |
|---|---|---|
| `documentation.platform-updated` | `platform-documentation` | `snapshot`: projectId, versionId, changedBy, changedAt — no content |
| `sub-project.documentation-updated` | `sub-project` | `snapshot`: name, status, versionId, changedBy, changedAt — no content |
| `sub-project.deployed` | `sub-project` | `data.versionId`, `data.name` |
| `file.uploaded` / `file.deleted` | `file` | `snapshot`: ownerType (`TICKET_ATTACHMENT`, `SUB_PROJECT_ATTACHMENT`, `PLATFORM_DOCUMENTATION_ATTACHMENT`, `EDITOR_IMAGE`, `USER_AVATAR`), ownerId, originalFilename, contentType, sizeBytes, uploadedBy/At — no content |

## VCS activity — aggregate `ticket` (the ticket the activity mentions)

| Type | Payload |
|---|---|
| `vcs.branch-created` / `vcs.commit-pushed` | `data.branchName` |
| `vcs.pull-request-opened` / `-merged` / `-declined` | `data.pullRequestId`, `title`, `url` |
| `vcs.pull-request-approvals-changed` | `data.pullRequestId`, `data.approvingReviewers` |
| `vcs.deployment-recorded` | `data.environment`, `status`, `deployedAt` |

## Users, roles, access — not project-scoped

| Type | Aggregate | Payload |
|---|---|---|
| `user.created` | `user` | `snapshot`: email, firstName, lastName, roleIds; `data.admin` |
| `user.changed` | `user` | `changedFields`, `snapshot`: email, firstName, lastName |
| `user.roles-changed` | `user` | `before.roleIds`, `snapshot.roleIds` |
| `user.password-changed` | `user` | — (who only) |
| `user-settings.saved` | `user-settings` | `data.keys` (which preferences, not their values) |
| `role.created` / `role.changed` / `role.deleted` | `role` | `snapshot`: name, resources (permission codes); `before` on change |
| `access-token.created` | `access-token` | `snapshot`: userId, name, tokenPrefix, scopes, expiresAt — never the token |
| `access-token.revoked` | `access-token` | `data.userId` |
| `sso-provider.configured` | `sso-provider` | `snapshot`: provider, enabled, displayName, clientId, tenantId, issuerUrl, autoProvisionUsers, clientSecretSet |

## Integrations & automation configuration

| Type | Aggregate | Payload |
|---|---|---|
| `automation-rule.upserted` | `automation-rule` | `snapshot`: name, enabled, trigger, conditions, actions; `data.created` |
| `automation-rule.deleted` | `automation-rule` | `data.name` |
| `webhook-subscription.created` / `.changed` | `webhook-subscription` | `snapshot`: eventTypes, targetType, **targetHost** (never the URL), enabled |
| `webhook-subscription.deleted` / `.secret-regenerated` | `webhook-subscription` | — |
| `vcs-connection.created` | `vcs-connection` | `snapshot`: provider, repoUrl |
| `vcs-connection.deleted` / `.secret-regenerated` | `vcs-connection` | — |
| `import-connection.created` | `import-connection` | `snapshot`: provider, baseUrl, sourceProject — no token, no account e-mail |
| `import.started` | `import-job` | `data.provider` |
| `import.finished` | `import-job` | `data.createdCount`, `skippedCount`, `failedCount`, `skippedAttachmentsCount`, `skippedCommentsCount` |
| `import.failed` | `import-job` | `data.createdCount`, `failedCount`, `errorType` |

Imported tickets, comments and attachments raise the regular `ticket.*` / `comment.*` / `file.*`
events with `actor.type = IMPORT` and the import job id as `correlationId`.

## Notifications

| Type | Aggregate | Payload |
|---|---|---|
| `notification.created` | `notification` | `snapshot`: userId, type, digest — not the notification text |
| `notification.read` | `notification` | `data.userId` |
| `notification-preference.changed` | `notification-preference` | `snapshot`: userId, projectId, eventType, mode |
