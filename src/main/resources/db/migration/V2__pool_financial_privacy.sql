-- Weddly V2: Group Gift Financial Privacy Controls

ALTER TABLE gift_pools
    ADD COLUMN financial_privacy_mode VARCHAR(32) NOT NULL DEFAULT 'HIDE_ALL'
        CHECK (financial_privacy_mode IN ('HIDE_ALL', 'SHOW_PROGRESS', 'SHOW_COLLECTED_AMOUNT'));
