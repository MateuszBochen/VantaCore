package vantaCore.application.project.domain.event;

import vantaCore.application.project.domain.ProjectAggregate;

import java.util.List;

/** A save of an existing project that actually changed something. changedSections names the
 sections that differ (see ProjectAggregate.changedSettingsSince) - consumers mapping statuses/issue
 types (e.g. an external mirror) check whether their mapping is still valid. Not dispatched for a
 save that changed nothing. */
public record ProjectSettingsWereChanged(ProjectAggregate project, ProjectAggregate previous, List<String> changedSections) {

    public ProjectSettingsWereChanged {
        changedSections = List.copyOf(changedSections);
    }
}
