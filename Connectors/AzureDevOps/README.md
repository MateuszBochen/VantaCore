# Azure DevOps mirror

Keeps a one-way copy of VantaCore tickets as Azure DevOps work items (VantaCore → Azure DevOps). A
separate container: it uses only the events VantaCore publishes to RabbitMQ
([Api/docs/events.md](../../Api/docs/events.md)) and its REST API, never its code or database.

It mirrors every ticket when it starts, then follows the changes as they happen.

Setting it up, limitations and troubleshooting: [user guide](docs/user-guide.md). This file is about running it and
how it works.

> Not run against a real Azure DevOps organization yet.

## Configuration

Copy [mirror.example.yml](mirror.example.yml) to `mirror.yml` and adjust it. Names are the ones people see
in both applications. At startup every name is checked, and all problems are listed at once.

- **Every issue type** has to be in `types` or in `ignoredTypes`, and every status its workflow uses needs a
  state. Otherwise some tickets would silently not be mirrored.
- **Tokens** stay in the environment. VantaCore: a personal access token of a user made for the mirror, who
  has the permissions `project:view`, `ticket:view` and `user:view`. Azure DevOps: a token with the scope *Work Items (Read & write)*.
- **`vantacore.serviceUser`** (optional): the e-mail of the user made for the mirror. Its own changes are not
  mirrored. Never put the account of a person there, whose changes would then be missing.

| Variable | Default | Description |
|---|---|---|
| `MIRROR_CONFIG` | `/etc/azure-devops-mirror/mirror.yml` | The configuration file |
| `MIRROR_STATE_DIR` | `/var/lib/azure-devops-mirror` | The connector's own database (one file, keep it on a volume) |
| `RABBITMQ_DSN` | `amqp://vantacore:vantacore@rabbitmq:5672` | Broker, `amqps://` for TLS. Percent-encode special characters of the password |
| `MIRROR_FOLLOW_EVENTS` | `true` | `false`: mirror every ticket once, then end |
| `MIRROR_HTTP_PORT` | `8080` | Health check and metrics |
| `MESSAGING_EXCHANGE` | `vantacore.events` | The exchange VantaCore publishes to |

## Running

It has its own [docker-compose.yml](docker-compose.yml) and joins the network of a running VantaCore. Step by step:
[user guide](docs/user-guide.md#step-by-step). In short, in this directory, with `.env` and `mirror.yml` filled in:

```bash
docker compose up -d --build
docker compose logs -f
```

To mirror every ticket once and end, use `docker compose run --rm --build -e MIRROR_FOLLOW_EVENTS=false mirror`. It
then exits with 1 when some tickets were refused; the log names each of them.

For staging, set `VANTACORE_NETWORK` and `RABBITMQ_DSN` in `.env`.

## What is mirrored

| Ticket | Work item |
|---|---|
| title, description (Markdown → HTML), status, estimate | `System.Title`, `System.Description`, `System.State`, the configured field |
| parent | hierarchy link, when the parent is mirrored too |
| assignees | `System.AssignedTo`: the first one by e-mail, as a work item has a single assignee |
| priority 0–4 (highest–lowest) | `Microsoft.VSTS.Common.Priority` 1–4: 0 and 1 both become 1 |

Images attached to a ticket need a VantaCore session, so only their name is kept. Comments, tags, attachments
and worklog are not part of the first version. The work item of a deleted ticket is moved to a state or deleted,
as `onDelete` says.

## Initial sync

- Parents are mirrored before their children. A ticket is not created twice, even when the connection breaks
  while its work item is being created: the next run looks for it by type, title and creation time.
- A ticket that has not changed costs no request to Azure DevOps, so an interrupted run just continues. For
  the same reason, an edit made in Azure DevOps stays until the ticket changes, then it is overwritten.
- A ticket that Azure DevOps refuses is reported and skipped, and tried again by the next run. An assignee it
  does not know is left out.
- When Azure DevOps asks to slow down (429, 503), the mirror waits as long as it is told.

## Events

- Events are applied one at a time, from the ticket they carry. One is acknowledged only after Azure DevOps
  confirmed the change; delivered again, it changes nothing.
- An event older than what the work item already shows is skipped, by its `sequence`, or by the time of the
  change when the work item comes from the initial sync.
- When Azure DevOps or VantaCore cannot be used (an outage, an expired token), events are tried again after 5 s,
  10 s, 20 s... up to 5 min, for as long as it takes. When Azure DevOps refuses the change itself, or a status is not mapped, the event goes
  to `azure-devops-mirror.failed`.
- A child that comes before its parent is linked once the parent has a work item.
- When the settings of a project change, its mapping is checked again. If it no longer fits, the problems are
  reported, the old mapping stays in use, and a ticket with an unknown type or status goes to the failed events.

## Queues

| Queue | Content |
|---|---|
| `azure-devops-mirror` | `ticket.#` and `project.#` events |
| `azure-devops-mirror.failed` | events that failed for good |

## Monitoring

The container is *unhealthy* while no event can be applied, for example during an outage of Azure DevOps, or when
a project no longer fits its mapping. The port is not published: both addresses are for the Docker network, and need no password.

`/actuator/health` tells the problem and since when, and the number of waiting and failed events.
`/actuator/prometheus` has, besides the usual ones:

| Metric | Meaning |
|---|---|
| `mirror_events_waiting` | events in the queue, without the ones waiting for a retry: how far behind the mirror is |
| `mirror_events_failed` | events in `azure-devops-mirror.failed`: worth an alert above 0 |
| `mirror_events_handled_total{outcome}` | `created`, `updated`, `deleted`, `unchanged`, `stale`, `ignored`, `failed` (set aside), `postponed` (tried again) |
| `mirror_mapping_problems` | what `mirror.yml` lacks since the settings of a project changed: worth an alert above 0 |
| `mirror_last_sequence` | highest sequence applied since the start |
| `mirror_last_delay_seconds` | time from the last applied change in VantaCore until it was in Azure DevOps |

## Failed events

The reason is in the log of the mirror, and with the event itself: in the RabbitMQ management UI, *Get messages*
on `azure-devops-mirror.failed` shows it in the header `X-Message-Stamp-...ErrorDetailsStamp`.

```bash
docker logs vantaCore-azure-devops-mirror 2>&1 | grep UnrecoverableMessageHandlingException
```

1. Fix the cause, usually a status missing in `mirror.yml`.
2. `docker restart vantaCore-azure-devops-mirror`: it reads the file and mirrors the current version of every
   ticket, so the work items are right again.
3. Empty the queue. Applying the events skips what is outdated by now; purging forgets them, except that the work
   item of a ticket deleted meanwhile would stay:

```bash
docker exec vantaCore-azure-devops-mirror java -jar app.jar messenger:failed:retry --force
docker exec vantaCore-rabbitmq rabbitmqctl purge_queue azure-devops-mirror.failed
```

## Development

Java 21, Spring Boot, [messenger-java](https://github.com/MateuszBochen/messenger-java). `mvn verify` needs
Docker: the tests start a RabbitMQ and fake both REST APIs.
