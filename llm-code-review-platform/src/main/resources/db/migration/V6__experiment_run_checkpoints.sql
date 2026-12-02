CREATE TABLE IF NOT EXISTS experiment_run_checkpoints (
    run_id VARCHAR(36) PRIMARY KEY,
    status VARCHAR(32) NOT NULL,
    total_items INTEGER NOT NULL,
    processed_items INTEGER NOT NULL,
    saved_items INTEGER NOT NULL,
    current_dataset_item_id VARCHAR(255),
    error_message TEXT,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    finished_at TIMESTAMP WITH TIME ZONE,
    dataset_name VARCHAR(255) NOT NULL,
    task INTEGER,
    context_type INTEGER,
    model_name VARCHAR(255),
    model_key VARCHAR(255)
);
