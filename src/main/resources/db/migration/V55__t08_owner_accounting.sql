-- T08 declares itself as T08_ACCOUNTING in its parameter catalog (tpi-accounting#375): the owner
-- code and the Kafka key of PARAMETER_CATALOG_DECLARED are the same value, so the previous
-- T08_BANK code is replaced everywhere it was stored. PAR-12 moves with it.
UPDATE administration.parameter_definition
SET owner_microservice = 'T08_ACCOUNTING'
WHERE owner_microservice = 'T08_BANK';

UPDATE administration.parameter_capability
SET owner_microservice = 'T08_ACCOUNTING'
WHERE owner_microservice = 'T08_BANK';

UPDATE administration.parameter_catalog_snapshot
SET owner_microservice = 'T08_ACCOUNTING'
WHERE owner_microservice = 'T08_BANK';

DELETE FROM administration.parameter_catalog_producer
WHERE owner_microservice = 'T08_BANK';

INSERT INTO administration.parameter_catalog_producer (owner_microservice, producer) VALUES
    ('T08_ACCOUNTING', 'tema-08-accounting-service')
ON CONFLICT (owner_microservice, producer) DO NOTHING;
