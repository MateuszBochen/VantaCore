# Mirroring VantaCore tickets to Azure DevOps

For the administrator who sets the mirror up and looks after it. How it works inside is in the
[README](../README.md).

## What to expect

- Every ticket of the chosen projects gets a work item, and follows the ticket within seconds.
- **One way only.** VantaCore is the original. An edit made in Azure DevOps to a mirrored field stays until the
  ticket changes, then it is overwritten. What the mirror does not write, such as comments, tags or the
  iteration, is left alone.
- Mirrored: title, description, type, status, priority, estimate, parent and one assignee.

## Step by step

You need Docker, a running VantaCore and a project in Azure DevOps. **Try it with a test project first**: the work
items it creates have to be removed by hand.

1. **Start VantaCore with its message broker**, in the main directory of the repository:

   ```bash
   MESSAGING_ENABLED=true docker compose -f .deploy/docker/docker-compose.yml --profile messaging up -d
   ```

   From now on always start it like this: without `MESSAGING_ENABLED=true` it stops sending changes.
2. **Create a token in VantaCore**: *Profile → Personal access tokens*. Its user needs the permissions `project:view`,
   `ticket:view` and `user:view`, and access to the projects. An account made for the mirror is best.
3. **Create a token in Azure DevOps**: *User settings* (the icon next to your picture) *→ Personal access tokens →
   New Token*, scope *Work Items: Read & write*. Its owner will be the author of the new work items. Note when it
   expires.
4. **Save both tokens**:

   ```bash
   cd Connectors/AzureDevOps
   cp .env.example .env          # then fill in both tokens
   ```
5. **Describe the mapping**: `cp mirror.example.yml mirror.yml` and fill it in, see below.
6. **Start the mirror**:

   ```bash
   docker compose up -d --build
   docker compose logs -f        # Ctrl+C only leaves the log
   ```

   It checks everything before it writes anything. When a name is wrong, the log lists all problems at once and the
   container keeps restarting: correct `mirror.yml`, then `docker compose restart`.
7. **Check it**: after `Following the changes of VantaCore` the tickets are in Azure DevOps. Change the status of one
   in VantaCore, and the work item follows within seconds.

| Later | Command, in `Connectors/AzureDevOps` |
|---|---|
| Is it well? | `docker compose ps` (*healthy*) |
| After editing `mirror.yml` | `docker compose restart` |
| After editing `.env` | `docker compose up -d` |
| Stop it; the changes wait in the queue | `docker compose down` |
| **Never**, unless the work items are to be created again | `docker compose down -v` |

## The mapping

| Part of `mirror.yml` | Meaning |
|---|---|
| `types` | VantaCore issue type → work item type |
| `ignoredTypes` | issue types that are not mirrored |
| `states` | VantaCore status → work item state, for all types |
| `types.<name>.states` | only the statuses that differ for this type |
| `types.<name>.estimateField` | the field that gets the estimate; none when left out |
| `onDelete` | a deleted ticket moves its work item to a state (`Removed` by default) or deletes it |
| `types.<name>.deletedState` | another state for deleted tickets of this type |
| `users` | people whose e-mail is not the same in both applications |

Every issue type of the project must be in `types` or `ignoredTypes`, and every status of a mirrored type needs a
state. Work item types and states depend on the process of the Azure DevOps project (Agile, Scrum, Basic...).

`mirror.yml` is read at the start: after editing it, `docker compose restart`.

## When the project changes in VantaCore

The mirror checks the mapping again as soon as the types or statuses of a project change. When something is no
longer mapped, for example after a new status or a renamed type:

- the log and `/actuator/health` name each problem, and the container turns *unhealthy*;
- the other tickets are still mirrored;
- a ticket with the new type or status is set aside in the queue `azure-devops-mirror.failed`.

Add the missing names to `mirror.yml` and restart the mirror. It then mirrors those tickets too. The README tells
how to empty the queue, under *Failed events*.

## Limitations

- Comments, tags, attachments, custom fields, related tickets, sprints and worklog are not mirrored. Of an image in
  a description only the name is kept.
- A work item has one assignee: of several, the first one by e-mail is taken.
- Priorities 0 and 1 both become 1, the highest one in Azure DevOps.
- A ticket whose type changes to an ignored one keeps its last work item, no longer updated.
- A ticket whose parent is not mirrored has no parent in Azure DevOps.
- Two tickets are never merged into an existing work item: what was in Azure DevOps before is not recognized.
- Without its state (the volume `vantacore-azure-devops-mirror_state`) the mirror no longer knows its work items and creates all of
  them again. Include the volume in your backups.

## Troubleshooting

`docker logs vantaCore-azure-devops-mirror` says what happened to each ticket. The most common messages:

| Message | What to do |
|---|---|
| `rejected the access token` | The token is wrong or expired. Set a new one and create the container again (`docker compose up -d`). Nothing is lost, the events wait |
| `denied access` | The owner of the token lacks a permission, or access to the project. VantaCore says the same about a token that is wrong or expired |
| `is neither in types nor in ignoredTypes` | Add the issue type to one of them |
| `has no state "..."` | The work item type has other states: choose one the message lists |
| `mirrored without its assignee` | Azure DevOps does not know this e-mail. Add the person to the project, or to `users` |
| `could not be mirrored` | Azure DevOps refused this ticket and the message tells why, often a required field or a rule of the process |
| `cannot be reached` | An outage or the network. The mirror tries again by itself |
| Nothing happens after a change | Was VantaCore started with `MESSAGING_ENABLED=true`? Is the change made by the `serviceUser`? |
