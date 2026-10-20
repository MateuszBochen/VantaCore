package vantaCore.application.project.domain.event;

import vantaCore.application.project.domain.ProjectAggregate;

/** First save of a project (no previous version existed). */
public record ProjectWasCreated(ProjectAggregate project) {
}
