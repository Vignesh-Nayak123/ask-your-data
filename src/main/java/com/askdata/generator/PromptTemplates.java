package com.askdata.generator;

/**
 * Prompt text copied from english2sql/prompts.py in the EnglishToSql repo
 * (SYSTEM_PROMPT and build_user), so a general LLM gets the same instructions
 * the fine-tuned model was trained with.
 */
final class PromptTemplates {

    static final String SYSTEM_PROMPT =
            "You are an expert data analyst. Given a SQLite database schema and a "
            + "question, write a single valid SQLite SQL query that answers it. "
            + "Respond with only the SQL query and nothing else.";

    private PromptTemplates() {
    }

    static String userMessage(String schema, String question) {
        return "Database schema:\n" + schema + "\n\nQuestion: " + question;
    }

    /**
     * Chat models often wrap the answer in a markdown code block. Returns just the SQL.
     */
    static String stripCodeFence(String text) {
        if (text == null) {
            return null;
        }
        String s = text.strip();
        if (s.startsWith("```")) {
            int firstNewline = s.indexOf('\n');
            s = firstNewline < 0 ? "" : s.substring(firstNewline + 1);
            int closing = s.lastIndexOf("```");
            if (closing >= 0) {
                s = s.substring(0, closing);
            }
        }
        return s.strip();
    }
}
