# VideoHunter

Primera beta de VideoHunter: navegador web integrado, detección inicial de direcciones multimedia y reproductor basado en AndroidX Media3.

## Compilar
Requiere JDK 17 y Gradle 8.9:
```bash
gradle assembleDebug
```

La APK beta usa el identificador `es.rubenseglop.videohunter.beta`, por lo que podrá convivir con la futura versión estable.

## Limitaciones de esta primera beta
La detección inicial reconoce URLs con extensiones multimedia comunes. No puede detectar todos los vídeos de todas las webs: streams protegidos por DRM, URLs blob y reproductores que ocultan sus fuentes requieren integraciones específicas. Chromecast, DLNA, descargas, QR y actualizaciones se incorporarán en siguientes versiones.
