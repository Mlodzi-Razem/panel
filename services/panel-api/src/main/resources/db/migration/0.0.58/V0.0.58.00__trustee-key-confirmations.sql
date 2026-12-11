-- An authenticated trustee attests to retaining the private key. No key material is stored.
CREATE TABLE election_trustee_key_confirmations (
    election_id BIGINT NOT NULL,
    member_id BIGINT NOT NULL,
    role TEXT NOT NULL DEFAULT 'TRUSTEE' CHECK (role = 'TRUSTEE'),
    confirmed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (election_id, member_id),
    FOREIGN KEY (election_id, member_id, role) REFERENCES election_trustees(election_id, member_id, role)
);
