-- Which push service a token belongs to: Apple's (apns) or Firebase (fcm), for the Android app. Every token kept so
-- far is Apple's.
ALTER TABLE push_tokens ADD COLUMN provider TEXT NOT NULL DEFAULT 'apns';
