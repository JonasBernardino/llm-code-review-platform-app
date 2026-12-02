-- New measurements include preparation in their wall interval. Historical values remain NULL.
ALTER TABLE experiment_run_checkpoints ADD COLUMN observation_started_at TIMESTAMPTZ;
ALTER TABLE experiment_run_checkpoints ADD COLUMN observation_protocol VARCHAR(255);
