# ComicVerse: visión y hoja de ruta

Este documento recoge el diseño original de la aplicación (definido en el proyecto de Claude "Aplicación lector de comic") y lo compara con lo que ya existe en este repositorio. Sirve como referencia para añadir las funciones diferenciadoras sin rehacer la base.

## Filosofía de interfaz: "El cómic es el héroe"

- **Minimalismo contextual.** La UI desaparece durante la lectura (edge-to-edge, sin barras de sistema) y solo aparece con gestos nativos de Android. Nada de botones flotantes permanentes.
- **Navegación por capas.**
  - Capa 0, Biblioteca: grid asimétrico tipo masonry con colores dinámicos de Material You extraídos de las portadas.
  - Capa 1, Lector: canvas inmersivo con gestos bidireccionales (horizontal para páginas, vertical para paneles).
  - Capa 2, Metadatos: bottom sheet deslizable que muestra información sin salir del contexto.

## Funciones esenciales (core)

- **Smart Panel Detection** con MLKit, respetando el bleed del arte.
- **Formatos híbridos**: CBZ, CBR, PDF y EPUB, más servidores OPDS (Komga, Kavita, Ubooquity) sin apps puente.
- **Modos de lectura contextuales**: detección automática de cómic americano, manga o webtoon.

## Funciones diferenciadoras

1. **Color Script Mode**: aura luminosa en los bordes de la pantalla OLED a partir de la paleta dominante de cada página.
2. **Sincronización semántica**: sincronizar el punto de atención dentro del panel entre dispositivos.
3. **Burbujas inteligentes**: traducción con OCR local como overlay no destructivo, y tipografía OpenDyslexic mediante segmentación.
4. **Ritmo narrativo**: modo "Cine" con hápticos en momentos de impacto y transiciones configurables.
5. **Widgets vivientes**: widgets que rotan paneles destacados de las series en curso.
6. **Anotaciones con stylus**: notas no destructivas guardadas como capas separadas.
7. **Modo Curador**: sugerencias de pausas narrativas con metadatos de ComicInfo.xml.

## Arquitectura técnica objetivo

- Pre-caching predictivo según el movimiento del dispositivo (acelerómetro).
- Compresión adaptativa: WebP/AVIF para páginas, thumbnails agresivos para la biblioteca (colecciones de más de 50 GB).
- Backup de progreso con Firebase, cifrado en el cliente (zero-knowledge).
- EPUB con **Readium**; CBR con la biblioteca nativa de **RARLAB (unrar) vía NDK**.
- Kotlin, Jetpack Compose, Material 3, Clean Architecture con MVVM, Hilt y Room.

## Estado actual frente a la visión

| Área | Visión | Estado en el repo |
|---|---|---|
| UI | Compose + Material 3 | Hecho (`ui/screens`, `ui/theme`) |
| CBZ / ZIP | zip4j | Hecho (`ZipExtractor`) |
| CBR / RAR | unrar nativo vía NDK | Parcial: JUnrar en Java (`RarExtractor`), sin NDK. JUnrar no abre RAR5 |
| PDF | Renderizado de páginas | Hecho con `PdfRenderer` de Android (`PdfExtractor`); PdfBox-Android también está incluido |
| EPUB | Readium | Pendiente: hoy se trata como contenedor de imágenes (`ImageExtractor`) |
| Detección de paneles | MLKit | Parcial: algoritmo propio por gutters y Sobel (`PanelDetector`), sin MLKit |
| Modos de lectura | Detección automática | Parcial: página, panel, continuo y webtoon, con elección manual |
| Biblioteca y progreso | Room | Pendiente: no hay base de datos; preferencias con DataStore |
| Inyección de dependencias | Hilt | Pendiente: los objetos se crean a mano en el ViewModel |
| Biblioteca masonry + Material You | Colores de portadas | Pendiente |
| OPDS | Komga, Kavita, Ubooquity | Pendiente |
| Funciones diferenciadoras 1 a 7 | | Pendientes |

## Orden sugerido

1. Room para biblioteca y progreso de lectura, y Hilt para la inyección de dependencias.
2. EPUB con Readium.
3. Biblioteca masonry con colores dinámicos y bottom sheet de metadatos.
4. Detección de paneles con MLKit, manteniendo `PanelDetector` como respaldo.
5. Color Script Mode, como primera función diferenciadora.
