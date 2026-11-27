package com.hanmadi.butler.core.eval;

import com.hanmadi.butler.core.eval.EvalEnums.ExpectedKind;
import com.hanmadi.butler.core.eval.EvalEnums.Split;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "eval_question")
public class EvalQuestion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 시험 Q1~Q20, 검증 D1~D22, 2차 검증 D24~D44 */
    @Column(nullable = false, unique = true, length = 10)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private Split split;

    @Column(nullable = false, columnDefinition = "text")
    private String text;

    /** 원본 파일의 '유형' 값 그대로(문서·공지·근거 없음·에너지 도구) */
    @Column(nullable = false, length = 20)
    private String category;

    @Enumerated(EnumType.STRING)
    @Column(name = "expected_kind", nullable = false, length = 10)
    private ExpectedKind expectedKind;

    @Column(name = "expected_doc_no", length = 10)
    private String expectedDocNo;

    @Column(name = "expected_value", length = 100)
    private String expectedValue;

    protected EvalQuestion() {
    }

    public EvalQuestion(String code, Split split, String text, String category, ExpectedKind expectedKind,
                        String expectedDocNo, String expectedValue) {
        if (expectedKind == ExpectedKind.DOC && expectedDocNo == null) {
            throw new IllegalArgumentException("문서 문항은 정답 문서 번호가 필요하다: " + code);
        }
        this.code = code;
        this.split = split;
        this.text = text;
        this.category = category;
        this.expectedKind = expectedKind;
        this.expectedDocNo = expectedDocNo;
        this.expectedValue = expectedValue;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public Split getSplit() { return split; }
    public String getText() { return text; }
    public String getCategory() { return category; }
    public ExpectedKind getExpectedKind() { return expectedKind; }
    public String getExpectedDocNo() { return expectedDocNo; }
    public String getExpectedValue() { return expectedValue; }
}
