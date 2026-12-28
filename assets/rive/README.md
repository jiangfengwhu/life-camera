# Rive State Machine Contract (`assets/rive/`)

`RiveInteractiveStage` in `lib/widgets/rive_interactive_stage.dart` binds directly
to Rive 0.15 (`RiveWidgetBuilder` + `FileLoader.fromAsset`).

Drop designer-authored `.riv` files here to override the built-in procedural
vector fallback automatically with zero Dart code changes:

1. `shutter_iris.riv`
   - Artboard: `ShutterIris`
   - State Machine: `ShutterSM`
   - Inputs:
     - `pressed` (Boolean) — mechanical shutter depression
     - `mode` (Number: `0` = Chronicle, `1` = Relic Folio)
     - `pulse` (Trigger) — shutter snap flash

2. `resonance_orb.riv`
   - Artboard: `ResonanceOrb`
   - State Machine: `ResonanceSM`
   - Inputs:
     - `phase` (Number: `0` = Idle, `1` = Scanning, `2` = Locked)
     - `rarity` (Number: `0..3`)
     - `tiltX` / `tiltY` (Number: `-1..1`)
     - `impact` (Trigger) — fires at stamp impact beat
