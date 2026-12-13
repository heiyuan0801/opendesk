DELETE FROM push_devices WHERE platform = 'android';

ALTER TABLE push_devices
    DROP CONSTRAINT push_devices_platform_mode_check,
    ADD CONSTRAINT push_devices_platform_check CHECK (platform = 'ios'),
    ADD CONSTRAINT push_devices_mode_check CHECK (mode IN ('direct', 'relay'));
