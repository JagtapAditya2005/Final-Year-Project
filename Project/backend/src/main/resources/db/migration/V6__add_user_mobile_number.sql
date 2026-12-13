-- Flyway Migration V6: Add required mobile_number column to users table
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS mobile_number VARCHAR(20);

-- Backfill from linked staff_profiles.phone where available
UPDATE users u
SET mobile_number = sp.phone
FROM staff_profiles sp
WHERE sp.user_id = u.id
  AND (u.mobile_number IS NULL OR BTRIM(u.mobile_number) = '')
  AND sp.phone IS NOT NULL
  AND BTRIM(sp.phone) <> '';

-- Backfill any remaining accounts (e.g., admin, teacher)
UPDATE users
SET mobile_number = CASE username
    WHEN 'admin' THEN '+91 9876543200'
    WHEN 'teacher' THEN '+91 9876543201'
    ELSE '+91 0000000000'
END
WHERE mobile_number IS NULL OR BTRIM(mobile_number) = '';

ALTER TABLE users
    ALTER COLUMN mobile_number SET NOT NULL;
