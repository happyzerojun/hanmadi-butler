package com.hanmadi.butler.core.eval;

/** 평가 관련 열거형 모음. */
public final class EvalEnums {

    private EvalEnums() {
    }

    /** TEST=고정 세트(보고용), DEV=검증 세트(조정용), HOLDOUT=블라인드(사람이 쓰고 AI는 열지 않음, 점수만). 설계 8.3 */
    public enum Split { TEST, DEV, HOLDOUT }

    public enum ExpectedKind { DOC, NOT_FOUND, TOOL }

    public enum SearchMode { BM25, VECTOR, HYBRID }

    public enum LlmMode { NONE, LIVE, RECORD, REPLAY }
}
