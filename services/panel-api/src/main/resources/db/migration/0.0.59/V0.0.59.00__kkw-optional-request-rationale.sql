-- Keep historical justifications, but allow requests without one.
ALTER TABLE kkw_requests DROP CONSTRAINT kkw_requests_rationale_check;
ALTER TABLE kkw_requests ADD CONSTRAINT kkw_requests_rationale_check CHECK (char_length(rationale) <= 5000);
ALTER TABLE kkw_requests ALTER COLUMN rationale SET DEFAULT '';
