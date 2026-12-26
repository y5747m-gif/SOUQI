# HandMotion AI — library export format (v1)

`My Gesture Library → Export` produces a plain JSON document. Importing it on any HandMotion AI install restores your gestures and sequences.

```jsonc
{
  "format": "handmotion-library",
  "version": 1,
  "exportedAt": 1735200000000,          // epoch ms
  "gestures": [
    {
      "id": "3f2504e0-4f89-11d3-9a0c-0305e82c3301",
      "name": "Banana twist",
      "actionType": "VOLUME_UP",          // enum name from ActionType.kt
      "actionConfigJson": "{\"steps\":1}",
      "templateJson": "{ … }",             // StoredTemplate, see below
      "sampleCount": 4,
      "confidenceThreshold": 0.7,
      "requiredHand": "RIGHT",             // or null = either
      "cancellationGestureId": null,
      "createdAt": 1735100000000,
      "enabled": true,
      "notes": ""
    }
  ],
  "sequences": [
    {
      "id": "8a3c…",
      "name": "Launch focus mode",
      "actionType": "OPEN_SETTINGS",
      "actionConfigJson": "{}",
      "gestureIdsJson": "[\"3f2504e0-…\",\"9b77ab5b-…\"]",   // ordered chain
      "maxGapMs": 1200,
      "requiredHand": null,
      "minConfidence": 0.6,
      "repetitionCount": 1,
      "cancellationGestureId": null,        // gesture id that cancels the chain
      "createdAt": 1735100000000,
      "enabled": true
    }
  ]
}
```

## `templateJson` — the trained personal classifier

```jsonc
{
  "gestureId": "3f2504e0-…",
  "hand": "RIGHT",
  "samples": [
    [ [22 floats], [22 floats], … ],   // repetition 1: per-frame feature vectors
    [ [22 floats], … ]                  // repetition 2
  ],
  "refLengths": [0.087, 0.091],
  "durationsMs": [2140, 2300],
  "recordedAt": 1735100000000
}
```

Feature layout (must match `GestureModels.FrameFeature`):

| Index | Meaning |
|---|---|
| 0–4 | finger extensions (tip→MCP / ref), thumb…pinky |
| 5–14 | joint angles (rad): thumb CMC, thumb IP, PIP×4, MCP×4 |
| 15–16 | palm direction (cos, sin) |
| 17–18 | wrist velocity direction (cos, sin) |
| 19 | wrist speed / ref, capped at 3 |
| 20 | pinch distance / ref |
| 21 | finger spread / ref |

## Import behaviour

- Format and version are validated; anything else is rejected with a clear error.
- On collision with an existing gesture `id`, the imported gesture gets a **fresh id** and any sequence referencing it (including `cancellationGestureId`) is remapped automatically.
- Existing gestures are never overwritten by an import — the result is a union of libraries.
