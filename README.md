# Random Video Clips (Android)

Standalone Android app. It uses Android's built-in MediaExtractor/MediaMuxer (no Termux and no bundled FFmpeg).

## Build
Push to `main` or run the GitHub Actions workflow manually. The workflow creates a debug APK and publishes it as a GitHub Release on pushes.

## Notes
- Designed for direct HTTP(S) MP4 URLs that support byte-range requests.
- Stream-copy cutting starts at the previous sync/keyframe, so actual start/end can differ slightly from the requested timestamp. This is the expected behavior without re-encoding.
- Some CDN links may expire, require headers/cookies, or block Android's media extractor.
- Output is saved to `Download/MEGA Downloads`.
