# Heart Rate Simulator

A small Android app that pretends to be a smartwatch: move a slider and it sends that heart rate over Bluetooth to [ResQNow](https://github.com/youssefmohamed79/resqnow).

**It does not measure anything.** Every value comes from the slider.

## The problem

Testing ResQNow's heart-rate alerts needs a device that can produce normal and abnormal readings on demand.

## Features

- Slider from 40 to 200 BPM
- Bluetooth Classic (RFCOMM) client with a paired-device picker
- Sends when you stop dragging, with intermediate updates limited to about one every 250 ms
- Connection status and error messages
- Debug mock mode over a local TCP socket (port 8765) for emulators

## How it works

1. Pair the two phones in Android settings.
2. On ResQNow, open the heart-rate screen and start listening.
3. In the simulator, tap connect and choose the ResQNow phone.
4. Move the slider. Each value is sent as one line of JSON:

```json
{"type":"HEART_RATE","bpm":80,"timestamp":1735000000000}
```

Service UUID: `00001101-0000-1000-8000-00805F9B34FB`

## Technologies

Java, XML layouts, Android SDK (min 23, compile 36), Material Components, Bluetooth Classic.

## Structure

```
app/src/main/java/com/resqnow/heartratesimulator/
  MainActivity          slider, permissions, status
  BluetoothClient       RFCOMM connection
  MockBluetoothClient   emulator test transport
```

## Contributions

The application code was generated with OpenAI Codex. My part was the concept, defining what it should do, and integrating it with ResQNow.

## Concepts involved

Client/server roles in Bluetooth, newline-delimited message framing, Android 12+ Bluetooth permissions, and throttling UI events.

## Challenges

A standard emulator has no reliable Bluetooth Classic radio, so the app includes a debug transport that sends the same messages over TCP.

## Setup and run

```bash
./gradlew assembleDebug      # gradlew.bat on Windows
```

Or open the folder in Android Studio and press Run.

## Future improvements

- Preset scenarios such as a gradual rise or a sudden drop
- Automatic reconnect

## Status

Working prototype. The debug build succeeded on 27 December 2026. A physical phone-to-phone Bluetooth test was not part of that check.
