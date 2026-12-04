# Justinity

Mod de Minecraft Java (NeoForge 1.21.1, hecho con MCreator 2026.2) para la materia Fundamentos de Inteligencia Artificial, UTSC, carrera ITIID.

Justinity es una entidad masculina que aparece junto al jugador al iniciar el mundo y le da una cama. Según cómo la trates se vuelve aliada o enemiga de verdad: sus decisiones salen de un estado de ánimo y una afinidad (de -10 a 10) que cambian con tus acciones, y aprende de cómo te portas con ella. No puede morir. En +7 de afinidad ya no hay vuelta atrás hacia el enemigo, y en -7 ya no hay vuelta atrás hacia el aliado.

## Integrantes

- Angel Uriel Zuñiga Paez
- Sergio Alejandro Aguilar Cordova
- Carlos Jacob Martinez Rodriguez

Profesor: José Manuel Galván Hernández.

## Qué hace

- **Ánimo y afinidad:** golpes, lo que escribes en el chat, regalos, matar mobs que le importan (aldeanos, lobos, slimes, murciélagos), flores, cultivos, minerales y más.
- **Aprendizaje:** recuerda tus acciones y se adapta a tu forma de tratarlo (medias móviles de amabilidad y agresividad, credibilidad de las disculpas, regalos interesados).
- **Aliado:** te sigue, te cubre en las peleas, mina y tala contigo según la herramienta que lleve, tiene mochila propia y te da regalos.
- **Enemigo:** te ataca, dispara y rompe solo lo que tú construiste, con un límite por minuto.
- **Conversación:** habla por el chat con un modelo de lenguaje (Groq, gratuito). Sin clave o sin internet responde con frases propias según su ánimo. También habla por su cuenta de vez en cuando.
- **Voz:** dice en voz alta lo que escribe, con una voz en español de Windows (funciona sin internet).
- **Cuidado de su existencia:** no aparece de forma natural, solo hay uno y, si desaparece del mundo, reaparece junto al jugador.

## Cómo está hecha la IA

Es un sistema híbrido: reglas y estados para decidir qué hace, aprendizaje en línea para adaptarse al jugador, un selector de prioridades (parecido a un árbol de comportamiento simplificado) para elegir la acción, y un modelo de lenguaje solo para el texto. Una validación revisa que lo que dice coincida con lo que realmente hizo. El detalle está en la documentación técnica del proyecto.

## Requisitos

- Java 21
- NeoForge 1.21.1
- MCreator 2026.2 (para abrir `justinity.mcreator` y editar la entidad y los procedimientos)
- Windows para la voz (en otros sistemas se usa el murmullo de aldeano)

## Cómo ejecutarlo

1. Clona el repositorio y ábrelo en IntelliJ IDEA (carpeta `justinity-mod`).
2. Ejecuta la configuración `Client` (o `gradlew runClient` desde la terminal).
3. Crea un mundo de supervivencia en dificultad Fácil o mayor.

## Configuración (clave de Groq)

La primera vez que corre se crea el archivo `run/config/justinity.properties`. Para que converse con el modelo de lenguaje:

1. Crea una clave gratuita en <https://console.groq.com/keys>.
2. Ponla en `groq_api_key=` dentro de ese archivo.

Ese archivo no se sube al repositorio. Sin clave el mod funciona igual, con frases de respaldo.

Otras opciones del archivo: `charla_minutos` (cada cuánto habla por su cuenta, 0 = nunca), `voz` (si/no), `voz_nombre`, `voz_velocidad` y `voz_volumen`.

## Comandos de prueba

- `/estadojustinity aliado | enemigo | neutral`: cambia su relación contigo al instante.
- `/estadojustinity voz`: dice una frase en voz alta.
- `/estadojustinity charla`: habla por su cuenta ahora mismo.
- `/estadojustinity quitar`: lo quita del mundo para comprobar que reaparece.

## Estructura del código (`src/main/java/net/mcreator/justinity`)

| Archivo | Qué hace |
| --- | --- |
| `JustinityIA` | Conversación con el modelo de lenguaje, reacciones y validación de coherencia |
| `JustinityMemoria` | Aprendizaje y memoria de lo que hace el jugador |
| `JustinityAfecto` | Cómo cambian el ánimo y la afinidad con las acciones |
| `JustinityAliado` | Comportamiento como aliado: seguir, pelear, regalar |
| `JustinityEnemigo` | Comportamiento como enemigo: atacar, disparar, romper lo construido |
| `JustinityTrabajo` | Minar y talar de forma natural |
| `JustinityInventario` | Mochila y equipo |
| `JustinityAparicion` | Existencia única, reaparición y rescate del vacío |
| `JustinityCharla` | Habla espontánea |
| `JustinityVoz` | Voz en español de Windows |
| `JustinityPruebas` | Comandos de prueba |

El estado base (ánimo, afinidad, decaimiento con el tiempo) está en procedimientos de MCreator dentro de `justinity.mcreator`.

## Documentación

La documentación técnica del proyecto (arquitectura, requisitos, técnicas de IA, pruebas, riesgos y plan) se entrega aparte en Word.
