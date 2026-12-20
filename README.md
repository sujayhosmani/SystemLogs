# SystemLogs

Android app for continuous background location tracking with offline storage and automatic sync.

## Features

- **Always-on tracking** - Foreground service with persistent notification
- **Survives reboot** - Boot receiver automatically restarts tracking
- **Offline storage** - Room database stores all locations locally
- **Auto-sync** - WorkManager syncs to your server when network is available
- **Network-aware** - Detects connectivity changes and syncs immediately when back online
- **Battery optimized** - Requests battery optimization exemption for uninterrupted tracking
- **Configurable** - Set server URL and tracking interval from the app

## Architecture

```
LocationTrackingService (Foreground Service)
    -> FusedLocationProvider (GPS/Network location)
    -> Room Database (offline storage)

LocationSyncWorker (WorkManager)
    -> Reads unsynced entries from Room
    -> POSTs JSON batch to configured server
    -> Marks entries as synced

BootReceiver
    -> Restarts service after device reboot

NetworkChangeReceiver
    -> Triggers immediate sync when network becomes available
```

## Server API

The app sends a POST request with this JSON body:

```json
{
  "deviceId": "uuid-string",
  "locations": [
    {
      "id": 1,
      "latitude": 12.9716,
      "longitude": 77.5946,
      "accuracy": 10.0,
      "altitude": 920.0,
      "speed": 0.0,
      "bearing": 0.0,
      "provider": "fused",
      "batteryLevel": 85,
      "networkType": "WIFI",
      "timestamp": 1703001234567,
      "isSynced": false
    }
  ]
}
```

## Setup

1. Open in Android Studio
2. Sync Gradle
3. Build and install on device
4. Grant all permissions (Location "Allow all the time", Notifications)
5. Disable battery optimization when prompted
6. Optionally set a server URL for remote sync

## Permissions Required

- `ACCESS_FINE_LOCATION` - GPS location
- `ACCESS_BACKGROUND_LOCATION` - Track when app is closed
- `FOREGROUND_SERVICE_LOCATION` - Foreground service with location type
- `RECEIVE_BOOT_COMPLETED` - Restart after reboot
- `INTERNET` / `ACCESS_NETWORK_STATE` - Sync to server
- `POST_NOTIFICATIONS` - Persistent tracking notification
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` - Prevent OS from killing service

## Build

```bash
./gradlew assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`
