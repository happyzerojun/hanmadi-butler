-- 블라인드(HOLDOUT) 평가 세트 추가(사용자 결정 2026-11-27). 개발자(AI)가 보지 않은 질문으로 점수만 잰다.
ALTER TABLE eval_question DROP CONSTRAINT IF EXISTS eval_question_split_check;
ALTER TABLE eval_question ADD CONSTRAINT eval_question_split_check CHECK (split IN ('TEST', 'DEV', 'HOLDOUT'));
ALTER TABLE eval_question ALTER COLUMN split TYPE VARCHAR(8);
ALTER TABLE eval_run DROP CONSTRAINT IF EXISTS eval_run_split_check;
ALTER TABLE eval_run ADD CONSTRAINT eval_run_split_check CHECK (split IN ('TEST', 'DEV', 'HOLDOUT'));
ALTER TABLE eval_run ALTER COLUMN split TYPE VARCHAR(8);
