package com.seogeo.llm;

public class BudgetExceededException extends LlmException {
    public BudgetExceededException(String message) {
        super(message, false);
    }
}
