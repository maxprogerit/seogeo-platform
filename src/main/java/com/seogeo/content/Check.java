package com.seogeo.content;

/**
 * One quality check. HARD failures block automatic approval and cost more score;
 * SOFT failures only lower the score.
 */
public record Check(String code, Level level, boolean passed, String message) {

    public enum Level { HARD, SOFT }

    static Check hard(String code, boolean passed, String message) {
        return new Check(code, Level.HARD, passed, message);
    }

    static Check soft(String code, boolean passed, String message) {
        return new Check(code, Level.SOFT, passed, message);
    }

    boolean failedHard() {
        return level == Level.HARD && !passed;
    }
}
