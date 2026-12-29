package net.vheerden.archi.mcp.registry;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import io.modelcontextprotocol.spec.McpSchema;

import net.vheerden.archi.mcp.RepoFiles;

/**
 * What the server publishes about a tool: its description plus, when the description names one, the tool's
 * guidance topic {@code archimate://tools/<name>}, which holds the longer form of its description and parameter
 * texts. A pin on published wording reads through here, so detail that moved from a short description into the
 * topic is still pinned, wherever it is published.
 */
public final class PublishedText {

    private static final String TOPIC_PREFIX = "archimate://tools/";

    /** How the sentence naming the tool's own topic starts; it is a pointer, not published text. */
    private static final String POINTER_START = "Full reference: archimate://tools/";

    private static final String DESCRIPTION_HEADING = "## Description\n\n";

    private PublishedText() {
    }

    /** The tool's description, followed by the body of the topic it names (if any). */
    public static String of(McpSchema.Tool tool) {
        return withTopic(tool.name(), tool.description());
    }

    /**
     * {@code text} (a description or a parameter text of {@code toolName}), followed by the tool's topic body.
     * A shortened text is made of sentences copied from the topic, so only its sentences the topic does not hold
     * (such as a refusal the server adds when a setting is on) are kept ahead of the topic: the published text
     * then carries each sentence once, as a reader of both would count it.
     */
    public static String withTopic(String toolName, Object text) {
        String own = text == null ? "" : String.valueOf(text);
        String topic = topic(toolName);
        if (topic.isEmpty()) {
            return own;
        }
        StringBuilder extra = new StringBuilder();
        for (String sentence : ToolTexts.sentences(own)) {
            if (!sentence.startsWith(POINTER_START) && !ToolTexts.standsWholeIn(sentence, topic)) {
                extra.append(extra.length() == 0 ? "" : " ").append(sentence);
            }
        }
        // From the topic's description on: the heading and the paragraph about the topic itself are not
        // published text of the tool, and a reader of the description starts at its first word.
        int at = topic.indexOf(DESCRIPTION_HEADING);
        String body = at < 0 ? topic : topic.substring(at + DESCRIPTION_HEADING.length());
        return extra.length() == 0 ? body : extra + "\n\n" + body;
    }

    /** The body of {@code archimate://tools/<toolName>}, or {@code ""} when the tool has no topic. */
    public static String topic(String toolName) {
        String rel = "tools/" + toolName + ".md";
        try (InputStream in = PublishedText.class.getClassLoader().getResourceAsStream("resources/" + rel)) {
            if (in != null) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new AssertionError("cannot read " + rel, e);
        }
        Path file = RepoFiles.root().resolve("net.vheerden.archi.mcp/resources/" + rel);
        return Files.exists(file) ? RepoFiles.read("net.vheerden.archi.mcp/resources/" + rel) : "";
    }

    /** The topic URI a shortened description names. */
    public static String topicUri(String toolName) {
        return TOPIC_PREFIX + toolName;
    }
}
