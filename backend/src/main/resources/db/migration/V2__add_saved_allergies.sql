-- Add saved_allergies column to allow users to persist their allergy profile
ALTER TABLE app_user ADD COLUMN IF NOT EXISTS saved_allergies VARCHAR(500) NOT NULL DEFAULT '';
