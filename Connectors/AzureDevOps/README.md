# Azure DevOps mirror

Keeps a one-way copy of VantaCore tickets as Azure DevOps work items (VantaCore → Azure DevOps). A
separate container: it uses only the events VantaCore publishes to RabbitMQ
([Api/docs/events.md](../../Api/docs/events.md)) and its REST API, never its code or database.

> **Status: skeleton.** It checks the configuration against both applications, declares its queues and
> ends. Tickets are not synchronized yet: the initial sync is VCP-17, the incremental one VCP-18.
> Once the queue exists it collects events, so don't start the mirror before you need it.

## Configuration

Copy [mirror.example.yml](mirror.example.yml) to `mirror.yml` and adjust it. Names are the ones people see
in both applications. At startup every name is checked, and all problems are listed at once.

- **Every issue type** has to be in `types` or in `ignoredTypes`, and every status its workflow uses needs a
  state. Otherwise some tickets would silently not be mirrored.
- **Tokens** stay in the environment. VantaCore: a personal access token of a user made for the mirror, who
  can view the projects (`project:view`). Azure DevOps: a token with the scope *Work Items (Read & write)*.

| Variable | Default | Description |
|---|---|---|
| `MIRROR_CONFIG` | `/etc/azure-devops-mirror/mirror.yml` | The configuration file |
| `MIRROR_STATE_DIR` | `/var/lib/azure-devops-mirror` | The connector's own database (one file, keep it on a volume) |
| `RABBITMQ_DSN` | `amqp://vantacore:vantacore@rabbitmq:5672` | Broker, `amqps://` for TLS. Percent-encode special characters of the password |
| `MESSAGING_EXCHANGE` | `vantacore.events` | The exchange VantaCore publishes to |

## Running

```bash
export MIRROR_VANTACORE_TOKEN=vc_pat_... MIRROR_AZURE_DEVOPS_TOKEN=...
MESSAGING_ENABLED=true docker compose -f .deploy/docker/docker-compose.yml \
  --profile messaging --profile azure-devops-mirror up -d
docker logs vantaCore-azure-devops-mirror
```

For staging, build the image first: `.deploy/docker/build.sh azure-devops-mirror`.

## What is mirrored

| Ticket | Work item |
|---|---|
| title, description (Markdown → HTML), status, estimate | `System.Title`, `System.Description`, `System.State`, the configured field |
| priority 0–4 (highest–lowest) | `Microsoft.VSTS.Common.Priority` 1–4: 0 and 1 both become 1 |

Images attached to a ticket need a VantaCore session, so only their name is kept. Comments, tags, attachments
and worklog are not part of the first version.

## Queues

| Queue | Content |
|---|---|
| `azure-devops-mirror` | `ticket.#` and `project.#` events |
| `azure-devops-mirror.failed` | events that failed for good |

## Development

Java 21, Spring Boot, [messenger-java](https://github.com/MateuszBochen/messenger-java). `mvn verify` needs
Docker: the tests start a RabbitMQ and fake both REST APIs. It has not been run against a real Azure DevOps
organization yet.
