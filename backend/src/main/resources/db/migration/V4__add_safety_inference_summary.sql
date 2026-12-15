ALTER TABLE saved_venue
  ADD COLUMN IF NOT EXISTS safety_inference_summary VARCHAR(500) NOT NULL DEFAULT '';
