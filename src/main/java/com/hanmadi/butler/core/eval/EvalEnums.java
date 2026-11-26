package com.hanmadi.butler.core.eval;

/** 평가 관련 열거형 모음. */
public final class EvalEnums {

    private EvalEnums() {
    }

    /** TEST=고정 세트(eval_questions.md, 보고용), DEV=검증 세트(dev_questions.md, 조정용). 설계 8.3 */
    public enum Split { TEST, DEV }

    public enum ExpectedKind { DOC, NOT_FOUND, TOOL }

    public enum SearchMode { BM25, VECTOR, HYBRID }

    public enum LlmMode { NONE, LIVE, RECORD, REPLAY }
}
