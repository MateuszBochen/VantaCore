package vantaCore.connector.azureDevOps;

import org.junit.jupiter.api.Test;
import vantaCore.connector.azureDevOps.mapping.MarkdownRenderer;
import vantaCore.connector.azureDevOps.mapping.ProjectMapping.TypeMapping;
import vantaCore.connector.azureDevOps.mapping.Ticket;
import vantaCore.connector.azureDevOps.mapping.UnmappedTicketException;
import vantaCore.connector.azureDevOps.mapping.WorkItemMapper;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkItemMapperTest {

    private static final UUID STATUS = UUID.randomUUID();
    private static final TypeMapping TYPE = new TypeMapping("User Story", "Microsoft.VSTS.Scheduling.StoryPoints", Map.of(STATUS, "Active"), "Removed");

    private final MarkdownRenderer markdown = new MarkdownRenderer();
    private final WorkItemMapper mapper = new WorkItemMapper(this.markdown);

    @Test
    void mapsTheFields() {
        assertThat(this.mapper.toFields(ticket(STATUS, "Pay", 0), TYPE)).containsExactlyInAnyOrderEntriesOf(Map.of(
            "System.Title", "Pay",
            "System.State", "Active",
            "System.Description", "<p><strong>now</strong></p>",
            "Microsoft.VSTS.Common.Priority", 1,
            "Microsoft.VSTS.Scheduling.StoryPoints", 3.0
        ));
    }

    @Test
    void alwaysHasATitleThatFits() {
        assertThat(this.mapper.toFields(ticket(STATUS, " ", 4), TYPE)).containsEntry("System.Title", "SH-1").containsEntry("Microsoft.VSTS.Common.Priority", 4);
        assertThat((String) this.mapper.toFields(ticket(STATUS, "x".repeat(300), null), TYPE).get("System.Title")).hasSize(255).endsWith("…");
    }

    @Test
    void refusesAStatusWithoutState() {
        assertThatThrownBy(() -> this.mapper.toFields(ticket(UUID.randomUUID(), "Pay", 2), TYPE)).isInstanceOf(UnmappedTicketException.class);
    }

    @Test
    void rendersMarkdown() {
        assertThat(this.markdown.toHtml("|a|b|\n|-|-|\n|1|~~2~~|")).contains("<table>", "<del>2</del>");
        assertThat(this.markdown.toHtml("a <script>alert(1)</script> [x](javascript:alert(1))")).doesNotContain("<script", "javascript:");
        assertThat(this.markdown.toHtml("![plan.png](/api/project/1/attachment/2/download) ![x](https://example.com/x.png)"))
            .contains("[plan.png]", "<img src=\"https://example.com/x.png\"").doesNotContain("/api/project");
        assertThat(this.markdown.toHtml(null)).isEmpty();
    }

    private static Ticket ticket(UUID status, String title, Integer priority) {
        return new Ticket(UUID.randomUUID(), "SH-1", UUID.randomUUID(), UUID.randomUUID(), status, null, title, "**now**", priority, 3, null, null, 0);
    }
}
