# Jsen Nova TV

Clean Android TV & Mobile IPTV architecture powered by the existing `jsen-tv` Cloud Firestore backend (`public_data/catalog_free_meta`, `catalog_free_0..N`, and `keys`).

## Features Included
- Strict global `LTR` layout orientation
- Top-header Theme Switcher (Classic Hub / Grid TV) right next to Language & Status
- Localized `strings.xml` for AR, FR, EN, and ES
- `GridTvActivity` with horizontal category strip and multi-column channel grid
- `LiveTvActivity` with ExoPlayer (Media3), DPad channel zapping, circular server buttons, and bottom channel bar (cold blue active, red focused)
- Local caching and session persistence via `Prefs`
