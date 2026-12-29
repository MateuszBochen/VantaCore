package vantaCore.connector.azureDevOps.mapping;

import org.springframework.stereotype.Component;
import vantaCore.connector.azureDevOps.mapping.ProjectMapping.TypeMapping;

import java.util.LinkedHashMap;
import java.util.Map;

/** The fields of the work item that mirrors a ticket, by reference name. The assignee and the parent
 aren't here: they need a lookup. */
@Component
public class WorkItemMapper {

    private static final int MAX_TITLE_LENGTH = 255;

    private final MarkdownRenderer markdown;

    public WorkItemMapper(MarkdownRenderer markdown) {
        this.markdown = markdown;
    }

    public Map<String, Object> toFields(Ticket ticket, TypeMapping type) {
        String state = type.states().get(ticket.statusId());
        if (state == null) {
            throw new IllegalStateException("The status " + ticket.statusId() + " of " + ticket.key() + " has no state in the mapping");
        }

        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("System.Title", title(ticket));
        fields.put("System.State", state);
        fields.put("System.Description", this.markdown.toHtml(ticket.description()));
        if (ticket.priority() != null) {
            fields.put("Microsoft.VSTS.Common.Priority", priority(ticket.priority()));
        }
        if (type.estimateField() != null) {
            fields.put(type.estimateField(), ticket.estimate());
        }

        return fields;
    }

    // Azure DevOps refuses a work item without a title, or with a longer one.
    private static String title(Ticket ticket) {
        String title = ticket.title() == null || ticket.title().isBlank() ? ticket.key() : ticket.title();

        return title.length() <= MAX_TITLE_LENGTH ? title : title.substring(0, MAX_TITLE_LENGTH - 1) + "…";
    }

    // VantaCore: 0 (highest) to 4 (lowest). Azure DevOps: 1 to 4. The reverse of what the import does.
    private static int priority(int priority) {
        return Math.min(4, Math.max(1, priority));
    }
}
