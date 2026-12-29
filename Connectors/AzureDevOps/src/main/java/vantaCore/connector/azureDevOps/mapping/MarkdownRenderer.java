package vantaCore.connector.azureDevOps.mapping;

import org.commonmark.Extension;
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Image;
import org.commonmark.node.Node;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.springframework.stereotype.Component;

import java.util.List;

/** Markdown of a ticket -> HTML of a work item. HTML typed in the Markdown is shown as text and
 never becomes markup in Azure DevOps. */
@Component
public class MarkdownRenderer {

    private static final List<Extension> EXTENSIONS = List.of(TablesExtension.create(), StrikethroughExtension.create());

    private final Parser parser = Parser.builder().extensions(EXTENSIONS).build();
    private final HtmlRenderer renderer = HtmlRenderer.builder().extensions(EXTENSIONS).escapeHtml(true).sanitizeUrls(true).build();

    public String toHtml(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return "";
        }
        Node document = this.parser.parse(markdown);
        document.accept(new LocalImages());

        return this.renderer.render(document).strip();
    }

    /** Images attached to the ticket need a VantaCore session, so Azure DevOps would show a broken one:
     only their name is kept. */
    private static final class LocalImages extends AbstractVisitor {
        @Override
        public void visit(Image image) {
            if (image.getDestination().startsWith("http://") || image.getDestination().startsWith("https://")) {
                return;
            }
            StringBuilder name = new StringBuilder();
            image.accept(new AbstractVisitor() {
                @Override
                public void visit(Image self) {
                    visitChildren(self);
                }

                @Override
                public void visit(Text text) {
                    name.append(text.getLiteral());
                }
            });
            image.insertBefore(new Text("[" + (name.isEmpty() ? "image" : name) + "]"));
            image.unlink();
        }
    }
}
