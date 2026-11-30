package com.askdata.generator;

/**
 * Turns a plain-English question into SQL.
 *
 * <p>Implementations: {@link English2SqlGenerator} (the fine-tuned model server),
 * {@link GatewaySqlGenerator} (a general LLM behind the Ollama gateway) and
 * {@link StubSqlGenerator} (fixed answers, no model needed). Exactly one is active,
 * chosen by the {@code askdata.generator} setting.
 */
public interface SqlGenerator {

    /**
     * @param question   the user's question in plain English
     * @param schemaDdl  CREATE TABLE statements describing the tables the SQL may use
     * @return the generated SQL, as the model wrote it (not yet adapted or validated)
     */
    String generate(String question, String schemaDdl);

    /** Short name reported in the API response, e.g. "english2sql". */
    String name();
}
