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
| CBR / RAR | unrar nativo vía NDK | Hecho con libarchive nativo (alineado a 16 KB), abre RAR5; JUnrar de respaldo |
| PDF | Renderizado de páginas | Hecho con `PdfRenderer` de Android (`PdfExtractor`); PdfBox-Android también está incluido |
| EPUB | Readium | Hecho: Readium 3.1 (`EpubReaderActivity`), posición guardada |
| Detección de paneles | MLKit | Parcial: corte recursivo XY (`XyCut`) detrás de `PanelDetectionEngine`. MLKit no trae detector de viñetas: hace falta un modelo TFLite entrenado |
| Modos de lectura | Detección automática | Hecho: ComicInfo.xml (manga/webtoon) y forma de las páginas; la elección manual se recuerda por cómic |
| Biblioteca y progreso | Room | Hecho: tabla `comics` con página, panel y posición EPUB |
| Inyección de dependencias | Hilt | Hecho (`di/AppModule`) |
| Biblioteca | Cuadrícula 2:3, lista y mosaico opcional | Hecho: cuadrícula uniforme 2:3 por defecto, lista, mosaico solo si hay PDF/EPUB, y colores Material You por portada |
| Ficha de metadatos (capa 2) | Bottom sheet | Hecho: ComicInfo.xml (serie, autores, sinopsis...) y datos del archivo, con los colores de la portada |
| Metadatos en línea | Rellenar lo que falta | Hecho: si el archivo no trae ComicInfo.xml se busca en segundo plano en Metron (cómic, cuenta gratuita, credenciales cifradas con Keystore) o AniList (manga y webtoon, sin cuenta), con caché en Room, límites de peticiones y botón «Buscar datos» para elegir la coincidencia |
| Metadatos de libros (EPUB y PDF) | Datos del archivo y en línea | Hecho: content.opf del EPUB y propiedades del PDF, ISBN buscado en las primeras y últimas páginas, nombre del archivo como último recurso; se completa con Open Library y, de respaldo, Google Books (clave opcional en Ajustes) |
| OPDS | Komga, Kavita, Calibre-Web, Ubooquity (OPDS 1.x: navegar, buscar, descargar) | Hecho (sin streaming página a página) |
| Color Script | Aura con la paleta de cada página | Hecho por página (`PageColors`); por viñeta, pendiente |
| Viñetas favoritas | Álbum propio | Hecho: corazón del lector, álbum en Explorar, compartir y fondo de pantalla |
| Funciones diferenciadoras 2 a 7 | | Pendientes (la sincronización ya guarda página y viñeta por Google Drive) |

## Orden sugerido

1. Servidores OPDS.
2. Color Script por viñeta en la lectura guiada (hoy cambia por página).
3. Modelo ML de viñetas conectado a `PanelDetectionEngine` cuando haya datos para entrenarlo.
