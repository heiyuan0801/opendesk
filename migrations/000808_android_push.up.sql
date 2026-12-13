ALTER TABLE push_devices
    DROP CONSTRAINT push_devices_platform_check,
    DROP CONSTRAINT push_devices_mode_check,
    ADD CONSTRAINT push_devices_platform_mode_check CHECK (
        (platform = 'ios' AND mode IN ('direct', 'relay')) OR
        (platform = 'android' AND mode = 'fcm' AND environment = 'production')
    );
