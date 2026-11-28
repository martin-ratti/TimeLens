# 📝 Changelog — TimeLens

Todos los cambios notables del proyecto se documentan en este archivo.

El formato está basado en [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/).

## [0.7.0] — 2026-11-28

### Corregido
- 🔔 **Auto-cancelación de `DailySummaryWorker`**: Reprogramación movida al final de `doWork()` usando `ExistingWorkPolicy.APPEND_OR_REPLACE`, y `ExistingWorkPolicy.KEEP` en `TimeLensApp.onCreate()` para no cancelar notificaciones retrasadas por Doze.
- ⏱️ **Precisión de `SessionCalculator` y `UsageDataSource`**:
  - Lookback de 6 horas previo a las `00:00:00` para capturar sesiones que cruzan medianoche.
  - Umbral de `5s` en `pendingPauseTime` para no fusionar pausas largas (PiP, pantalla partida, llamadas) como uso continuo.
  - Descarte de sesiones huérfanas sin evento de cierre en días históricos para evitar picos falsos hasta `23:59:59`.
  - Auto-exclusión explícita de TimeLens (`context.packageName`), blacklist evaluada antes que whitelist y matching preciso de Ajustes del sistema.
  - Corrección de `peakHour == 0` en días sin uso (no penaliza -15 pts ni muestra "Pico nocturno") y `calculateProductiveHour` acotado a la hora actual durante la madrugada (`00:00..07:59`).
- 🛡️ **Integridad en Workers y Caché**:
  - Guards de `hasUsagePermission()` antes de persistir resúmenes en Room desde `DailySyncWorker`, `UsageAlertWorker`, `DailySummaryWorker` y `syncRealHistoricalDays()`.
  - Verificación del retorno booleano `shown` antes de marcar alertas como enviadas en `UsageAlertWorker`.
  - Invalidación automática de caché ante cambio de fecha y actualización de `LocalTime`/`LocalDate` en `ON_RESUME`.
- 🎨 **UX y Sistema**:
  - `MainActivity` actualiza `SystemBarStyle` dinámicamente al cambiar el tema.
  - `"Ver diagnóstico del día"` desde Ajustes respeta el modo contextual (diurno vs nocturno) según la hora real.
  - Refresco silencioso en `ON_RESUME` en Home e Historial, y verificación de `POST_NOTIFICATIONS` con redirección a Ajustes del sistema tras denegación persistente.

### Optimizado
- 🔋 **Batería y I/O en segundo plano**:
  - `WidgetUpdateWorker` se programa únicamente cuando hay widgets activos (`onEnabled`/`onDisabled`) con intervalo de 30 min, `setRequiresBatteryNotLow(true)` y verificación de pantalla encendida.
  - `includeIcons = false` y persistencia condicional en Room para evitar decodificar bitmaps y escrituras redundantes en Workers.
  - Adopción de `getEventModelsForRange()`, 1 sola query `getAllDates()` en backfill acotado a 10 días y unificación de `WeeklyBarChart` en 1 único `Canvas`.
  - Eliminación del canal fantasma `timelens_monitor` y código muerto (`GetTopAppsUseCase`, `GetWeeklyTrendUseCase`, `buildForegroundNotification`, etc.).

### Agregado
- 🎯 **Panel centralizado de Límites Activos** en Home y Ajustes + badges/progreso de límite en `AppUsageCard`.
- 🌙 **Horario configurable de Resumen Nocturno y Horas de Silencio** en Ajustes.
- 🏷️ **Categorías personalizadas por app y lista de Apps ignoradas** desde `AppDetailScreen` y Ajustes.
- 🔥 **Rachas de bienestar (Streaks) y comparativa semana vs semana** en `HistoryScreen`.
- 📍 **Línea de tiempo real de sesiones** en `AppDetailScreen` (`UsageRepository.getSessions()`).
- 🧩 **Widgets Glance adaptativos día/noche** con tap directo al detalle de app y botón de refresh (`ActionCallback`).
- 💾 **Backup y Restauración JSON local** de preferencias e historial, más test instrumentado `TimeLensMigrationTest` (`MigrationTestHelper`).

## [0.6.0] — 2026-09-30

### Agregado
- 🛡️ **Integridad 100% Real del Historial de Uso (Cero Datos Simulados o Inventados)**:
  - **Eliminación Total del Backfill Artificial**: Removido por completo el algoritmo `backfillHistoricalDays()` que estimaba desbloqueos con fórmulas aritméticas `(50 + (i * 7) % 35)`, horas pico ficticias `(14 + i) % 24` y duraciones de sesión continua arbitrarias divididas por dos (`totalTimeMs / 2`).
  - **Sincronización Nativa con `UsageEvents`**: Incorporado `getEventsForRange()` en `UsageDataSource` y `syncRealHistoricalDays()` en `UsageRepositoryImpl` para consultar directamente al kernel/sistema operativo Android los eventos reales y procesarlos con `SessionCalculator.calculateMetrics()`.
  - **Purga Atómica en Room**: Nuevas consultas `@Query` en `DailyUsageDao` (`deleteArtificialRecords`) y `AppDailyUsageDao` (`deleteOrphanedRecords`) que eliminan automáticamente cualquier registro histórico generado con fórmulas artificiales del pasado o días caducados.
  - **Transparencia Absoluta**: Si Android no cuenta con eventos para una fecha pasada, la app no inventa días ni métricas; `HistoryScreen` y `AppDetailScreen` se adaptan dinámicamente mostrando con honestidad los días efectivamente registrados (`"1 día registrado"` vs `"X días reg."`).
- 📊 **Rediseño Enriquecido de `AppDetailScreen` (UX / UI de Alto Impacto)**:
  - Header con acciones directas del sistema: botón "Abrir app" (`Intent(ACTION_MAIN)`) y botón "Ajustes de app" (`ACTION_APPLICATION_DETAILS_SETTINGS`).
  - Grid de 6 KPIs enriquecidos: Tiempo hoy con porcentaje sobre el total diario, Aperturas con frecuencia estimada entre usos, Sesión máxima continua, Promedio por sesión, Horario pico de mayor concentración y Tendencia semanal comparativa.
  - Tarjeta de Bienestar Contextual por aplicación (`AppWellnessInsightCard`) con consejos inteligentes y dinámicos según el tipo y tiempo de consumo.
  - Gráfico de actividad por hora (24hs) con chip resaltador del horario pico en `NeonCyan`.
- 🔍 **Auditoría Completa de Datos Hardcodeados**:
  - Verificación y garantía de que ninguna métrica, recomendación o consejo en `GetWellnessReportUseCase`, `DailyDebriefBottomSheet`, `HomeScreen`, `AppDetailScreen`, `HistoryScreen` y workers de segundo plano contenga valores simulados o fijos en el código.

### Corregido
- 🐛 **Crash de Coil en Detalle de App**:
  - Reemplazo de `AsyncImage` por el componente nativo de Compose `Image(bitmap = icon)` en `AppDetailScreen`, solucionando el fallo `IllegalArgumentException: Unsupported type: ImageBitmap`.
- 🧭 **Comportamiento de Inicio en Barra de Navegación**:
  - Corrección en `AppNavHost` y `HomeScreen` donde el flag de navegación profunda del diagnóstico (`openDebriefOnHome`) permanecía activo y abría el diálogo accidentalmente al tocar "Inicio".
- 🎨 **Consistencia Visual Neón**:
  - Supresión del color dinámico forzado de Material You en favor de la identidad artesanal Cyberpunk Neón con temas Sistema, Oscuro y Claro de alto contraste.

## [0.5.0] — 2026-09-30

### Agregado
- 🎯 **Fase 2 (Motor de Métricas) — 100% Completada**:
  - **Momento más productivo**: Cálculo de la franja horaria diurna (08:00 a 20:00) con menor uso del dispositivo, reconociendo el período de máxima concentración del usuario.
  - **Manejo robusto de límites temporales**: Corte inteligente de sesiones que cruzan la medianoche (clamp a las 00:00:00 del día actual), descarte de sesiones corruptas o anómalas mayores a 12 horas y cierre ordenado ante eventos de apagado del dispositivo (`DEVICE_SHUTDOWN`).
  - **Integración transversal**: Métrica agregada a `DaySummary`, visualizada en la cuadrícula 2x2 de `HomeScreen` con ícono Material `CenterFocusStrong`, reflejada en `DailyDebriefBottomSheet` y evaluada en el motor de recomendaciones.
- 🌟 **Pull-to-Refresh y Actualización en Tiempo Real en HomeScreen**:
  - Implementación nativa de `PullToRefreshBox` de Material 3 con indicador `NeonBlue`.
  - Recálculo inmediato de eventos y métricas de pantalla con feedback háptico (`LocalHapticFeedback`) al deslizar.
- 🎯 **Límites Diarios de Tiempo por Aplicación (App Limits)**:
  - Almacenamiento y reactividad de límites por paquete en `UserPreferencesManager`.
  - Nueva tarjeta interactiva `AppLimitCard` en `AppDetailScreen` con barra de progreso, porcentaje y alerta visual (`NeonRed` si excede, `NeonOrange` al 80%).
  - Diálogo modal `AppLimitDialog` con selección rápida de duraciones (15m, 30m, 45m, 1h, 1h 30m, 2h, 3h) y opción para eliminar límites.
  - Alertas preventivas proactivas en `TimeLensNotificationManager` y `UsageAlertWorker` con navegación profunda hacia la app correspondiente.
- 🎨 **Selector de Tema Completo (Sistema / Modo Oscuro / Modo Claro) + Material You**:
  - Modelo `ThemeMode` (`SYSTEM`, `DARK`, `LIGHT`) e integración reactiva en `TimeLensTheme` y `MainActivity`.
  - Tarjeta de Apariencia en Ajustes con 3 botones segmentados estilizados y switch opcional para *Color Dinámico (Material You)* en Android 12+.
- 🔒 **Onboarding Moderno con Detección Automática de Permisos**:
  - Rediseño con estética neón y 3 tarjetas de propuesta de valor y privacidad (100% Offline, Cero Rastreo, Batería Eficiente).
  - Detección automática en tiempo real con `LifecycleResumeEffect` al volver de Configuración del sistema.
- 🧪 **Suite Integral de Tests Unitarios (~100% de Cobertura de Lógica de Negocio)**:
  - **70 tests unitarios** implementados y pasando al 100% sin dependencias de emulador.
  - 12 suites cubriendo `SessionCalculator`, `GetWellnessReportUseCase`, `TimeFormatter`, casos de uso de Clean Architecture, modelos de dominio, mapeadores Room/Domain, `UserPreferencesManager`, `HomeViewModel`, `HistoryViewModel`, `AppDetailViewModel`, `SettingsViewModel` y `UsageRepositoryImpl`.
  - Integración de **MockK** (`1.13.12`) y **Kotlinx Coroutines Test** (`1.9.0`) con `MainDispatcherRule` y configuración de Gradle `testOptions.unitTests.isReturnDefaultValues = true`.
  - Documentación técnica detallada en [`TESTING.md`](TESTING.md).

### Corregido
- 🐛 **Mapeo de Duración de Sesión en Room**:
  - Corrección de asignación posicional en `DailyUsageEntity.toDomain` que fijaba `durationMs` en cero en lugar del valor real almacenado.
- ⚙️ **Inyección de SharedPreferences para Testing**:
  - `UserPreferencesManager` refactorizado para permitir constructores directos con `SharedPreferences` en memoria (`FakeSharedPreferences`), eliminando fallos con clases abstractas del contexto en JVM.

## [0.4.0] — 2026-09-30

### Optimizado
- 🚀 **Rendimiento Extremo en Home y Listas**:
  - Eliminación de la sobrecarga de Coil durante el scroll: los íconos de aplicaciones ahora se convierten una única vez a `ImageBitmap` en memoria y se renderizan de forma nativa directamente en el canvas de Compose con `Image(bitmap = ...)`.
  - Supresión de corrutinas y recomposiciones continuas en cada tarjeta: `LinearProgressIndicator` ahora consume `{ progress }` directamente sin disparar ticks de 60/120 Hz por ítem.
  - Reducción del uso de memoria y recolección de basura en `CircularProgressCard`: memorización de `Brush.sweepGradient` con `remember`, evitando la creación de shaders nativos en cada frame de dibujo.
  - Verificación en dispositivo físico Motorola edge 50 fusion (`ZY22KK29KP`) mediante `dumpsys gfxinfo`: 0 janks por subida de bitmaps, mediana de tiempo por frame de 11 ms y GPU en 5 ms, garantizando una tasa de refresco fluida a 60/120 Hz.
- 🔁 **Animaciones Inteligentes y No Repetitivas**:
  - `CircularProgressCard` utiliza `rememberSaveable`, garantizando que la animación de entrada solo se ejecute al inicio y no se reinicie a cero al scrollear o volver a la parte superior.
- 💳 **Rediseño Unificado de Tarjetas KPI (`StatCard`)**:
  - Contenedor con borde tenue con tinte de acento de neón (`BorderStroke(1.dp, accentColor.copy(alpha = 0.18f))`).
  - Badge para íconos en contenedor squircle redondeado (`RoundedCornerShape(10.dp)`) con fondo suave translúcido (`accentColor.copy(alpha = 0.14f)`).
  - Jerarquía tipográfica pulida y adaptativa para evitar desbordes y cortes de texto en pantallas compactas (360dp a 390dp).
  - Unificación visual transversal aplicada en `HomeScreen`, `AppDetailScreen` y `HistoryScreen`.

- 💡 **Motor de Recomendaciones Dinámicas y Contextuales (Sin Hardcoding)**:
  - Análisis exhaustivo de los hábitos reales del usuario en [`GetWellnessReportUseCase`]:
    - **Control y meta**: cálculo de exceso exacto con tips para pausar pantallas o felicitación con tiempo restante disponible.
    - **Desbloqueos compulsivos**: conteo real de aperturas y pautas para agrupar consultas o alejar el móvil del campo visual.
    - **Fatiga visual**: detección de la aplicación específica de sesiones maratónicas (ej. Instagram, TikTok) con técnica Pomodoro o regla 20-20-20.
    - **Balance por categorías**: consejos específicos si predominan redes sociales (>35%), juegos, videos o herramientas productivas.
    - **Evolución diaria**: cálculo porcentual de reducción o aumento respecto a la jornada anterior.
  - [`DailyDebriefBottomSheet`] renderiza una lista de múltiples recomendaciones estructuradas en tarjetas con íconos vectoriales, badges de categoría y tips de acción concretos.
- ⏰ **Adaptabilidad Temporal y Apertura Inteligente**:
  - **Apertura manual en cualquier momento ("cuando quiero")**: interfaz atemporal ("Diagnóstico de Hábitos de Hoy", ícono vectorial `Insights`, botón "Entendido") sin alusiones forzadas a la noche o a ir a dormir.
  - **Apertura desde la notificación de las 22:00 hs ("revisión nocturna")**: deep link `"daily_summary_night"` activa el modo Cierre Nocturno ("Tu Cierre del Día", ícono `Bedtime`, botón "A descansar" y tarjeta destacada de revisión para desconectar antes de dormir).

- 🎨 **Consistencia Visual con Material Icons (Sin dependencia de emojis en texto)**:
  - Reemplazo transversal de emojis embebidos en cadenas de texto por componentes nativos `Icon` de la biblioteca extendida de Material Icons (`androidx.compose.material.icons`).
  - Badges de estado en `WellnessSummaryCard` y `DailyDebriefBottomSheet` utilizan íconos vectoriales dinámicos (`CheckCircle`, `Balance`, `WarningAmber`, `ErrorOutline`).
  - Chips de score utilizan `Icons.Outlined.Speed` con estilo neón a juego.
  - Diálogo de Acerca de en Ajustes estilizado con `TrackChanges`, `Shield` y `Person` vectoriales.
- 🧭 **Navegación de Ajustes desde Home**:
  - El botón de configuración en la barra superior de Home ahora sincroniza de manera limpia con la barra de navegación inferior (`popUpTo` al destino inicial con `launchSingleTop = true`), evitando pantallas duplicadas o estados rotos en la pila de navegación.
- 🛡️ **Protección contra divisiones por cero**:
  - Validación defensiva para evitar valores `NaN` en cálculos de progreso cuando el tiempo total o meta diaria sea 0.
- 🔔 **Manejo Dinámico de Permiso `POST_NOTIFICATIONS` en Android 13+**:
  - Corrección de fallos silenciosos al pulsar botones de prueba de notificaciones cuando el permiso no estaba otorgado por el sistema.
  - Inclusión de banner de advertencia visual en la pantalla de Ajustes con botón para conceder el permiso en un solo toque, y disparo automático del diálogo nativo del sistema al interactuar con las pruebas.

### Agregado
- 🌙 **ModalBottomSheet Interactivo de Cierre del Día (`DailyDebriefBottomSheet`)**:
  - Unificación completa de la experiencia de bienestar en `HomeScreen`, suprimiendo pantallas separadas redundantes y duplicación de listas de apps.
  - Diseñado como un debrief reflexivo ágil para el final del día:
    - **Score de Bienestar (0 a 100 pts)** con badge circular y diagnóstico cualitativo (*"🌿 Hábitos Saludables"*, *"⚖️ Uso Equilibrado"*, etc.).
    - **Puntos clave de hábitos**: resumen conciso de desbloqueos, sesiones continuas y ritmo vs objetivo sin repetir datos crudos.
    - **Consejo nocturno destacado**: recomendación de ergonomía y descanso para desconectar antes de dormir.
    - **Acciones directas**: botón para compartir resumen formateado y botón *"A descansar"* para cerrar el modal.
  - **Integración y disparadores fluidos**:
    - Botón de luna en la barra superior de `HomeScreen`.
    - Chip de score y botón *"Ver cierre del día"* en la tarjeta [`WellnessSummaryCard`](file:///C:/Users/Marto/Desktop/TimeLens/app/src/main/java/com/timelens/app/presentation/components/WellnessSummaryCard.kt).
    - Botón *"Ver cierre del día de hoy"* en la pantalla de Ajustes.
    - Despliegue automático al tocar la notificación nocturna o de prueba mediante navegación profunda.
- 🧘 **Tarjeta Interactiva de Diagnóstico y Resumen de Bienestar (`WellnessSummaryCard`)**:
  - Nueva tarjeta inteligente ubicada en la pantalla de inicio (`HomeScreen`) justo después de los KPIs de uso.
  - **Diagnóstico multidimensional en tiempo real**:
    - Frecuencia y compulsividad de desbloqueos (alerta si supera 60/día).
    - Detección de sesiones maratónicas (>= 40 min continuos) con recomendación de descanso visual (regla 20-20-20).
    - Evaluación de ritmo frente a la meta diaria y comparativa con el día anterior.
    - Detección de uso nocturno tardío y predominio de redes sociales o entretenimiento.
  - **Diseño visual inmersivo**:
    - Borde dinámico con gradiente neón según nivel de alerta (Excelente, Moderado, Atención o Crítico).
    - Carrusel paginado interactivo con botones prev/next para navegar por todas las observaciones detectadas en la jornada.
    - Bloque de consejo práctico accionable para reducir el desgaste cognitivo y fatiga visual.
  - Sincronización con el resumen diario programado (`DailySummaryWorker`) a las 22:00 hs.
- 🏷️ **Filtro interactivo por Categorías en Inicio**:
  - Fila interactiva con chip *"Todas"* y chips por categoría que filtran instantáneamente la lista de aplicaciones más usadas.
- 📈 **Rediseño Completo de la Pantalla de Tendencias (`HistoryScreen`)**:
  - Estructura 100% scrolleable con `LazyColumn`.
  - Tarjetas KPI semanales: Total semanal acumulado, promedio diario y total de desbloqueos.
  - Tarjetas de destaque para Mejor día (menor uso) y Mayor uso con badges informativos.
  - Desglose día por día de la semana con barra proporcional, cantidad de desbloqueos y la aplicación más usada de cada jornada.
- 📊 **Interactividad en Gráficos Nativos**:
  - `HourlyBarChart`: Toque en cualquier barra para ver la franja horaria y duración exacta.
  - `WeeklyBarChart`: Toque en cualquier día para ver la fecha completa y tiempo exacto formateado.
- 🔔 **Sistema Integral de Notificaciones Inteligentes (Fase 5 Completa)**:
  - 3 canales dedicados (`NotificationChannel`): Alertas de bienestar, Resumen nocturno y Monitoreo en segundo plano.
  - Alerta automática al superar el objetivo diario de horas de pantalla.
  - Detección y alerta de sesiones continuas prolongadas (>= 60 min en apps distractoras).
  - Alerta de nueva sesión récord comparando con el histórico semanal.
  - `DailySummaryWorker` con `WorkManager` programado para las 22:00 hs con comparativa y app más usada.
  - `UsageMonitorService` para monitoreo en primer plano (`dataSync`).
  - Gestión del permiso en tiempo de ejecución `POST_NOTIFICATIONS` en Android 13+.
  - Panel de pruebas de notificaciones en la pantalla de Ajustes con disparador de alertas y simulación de resumen en tiempo real.

---

## [0.3.0] — 2026-09-26
 
### Agregado
- 🔍 **Pantalla de Detalle de Aplicación (`AppDetailScreen`)**:
  - Encabezado interactivo con ícono oficial, nombre limpio de app y badge con categoría de uso.
  - 4 tarjetas KPI: Tiempo acumulado hoy, cantidad de aperturas, duración de la sesión más larga y duración promedio por sesión.
  - Gráfico interactivo por hora (`HourlyBarChart`) que desglosa el uso en las 24 horas del día actual (00:00 a 23:00).
  - Gráfico de tendencia histórica (`WeeklyBarChart`) mostrando el uso de los últimos 7 días específicos para esa app.
- 🌓 **Modo Claro y Oscuro 100% Dinámico**:
  - Definición completa de `LightColorScheme` en Material Design 3 con fondo slate y tarjetas blancas de alto contraste.
  - Conexión reactiva en `MainActivity` mediante `UserPreferencesManager` (DataStore) para aplicar el cambio inmediatamente al tocar el switch en Ajustes sin requerir reinicio de la app.
  - Migración de todas las pantallas y tarjetas para consumir `MaterialTheme.colorScheme` de manera adaptativa.
- 🤝 **Compartir TimeLens (Share Intent)**:
  - Reemplazo de la función de exportación de CSV por un diálogo amigable de compartir usando el selector nativo de Android (`Intent.ACTION_SEND` con `Intent.createChooser`).
  - Mensaje cálido invitando a amigos a probar TimeLens junto con el enlace al repositorio oficial.
- ℹ️ **Diálogo "Acerca de" rediseñado**:
  - Visualización por tarjetas con la Misión de bienestar digital, garantía de Privacidad 100% Local (sin telemetría ni servidores externos), autoría (Martín Ratti) y botón directo para abrir el repositorio de GitHub en el navegador.
- 🏷️ **Categorización inteligente de aplicaciones**:
  - Detección y clasificación automática de apps (`Social`, `Entretenimiento`, `Productividad`, `Juegos`, `Educación`, `Salud y Bienestar`, `Herramientas`, `Otros`) con badges de colores personalizados.

### Corregido
- ⏱️ **Cálculo de Tiempo de Pantalla Sincronizado**:
  - Solución al error donde el tiempo reportado excedía las 24 horas diarias por sumas directas de paquetes en segundo plano o eventos superpuestos.
  - Implementación de un algoritmo basado en intervalos temporales combinados en `SessionCalculator`, igualando con exactitud los minutos reportados por Bienestar Digital (Digital Wellbeing) de Android.
- 🚫 **Filtrado de Aplicaciones del Sistema**:
  - Exclusión de Launchers del sistema (ej. Nova Launcher, Pixel Launcher, OneUI Home), System UI y la propia app TimeLens de las estadísticas para reflejar únicamente las apps utilizadas por el usuario.
- ⚡ **Optimización de Rendimiento y Carga de UI**:
  - Implementación de caché en memoria de nombres de apps e íconos en `UsageDataSource`, eliminando el lag y jitter en las listas de Compose.

---

## [0.2.0] — 2026-09-25

### Agregado
- 🧭 Navegación principal con `AppNavHost` y barra inferior (`NavigationBar` de Material 3).
- 📱 Pantalla de bienvenida y solicitud de permisos: `OnboardingScreen`.
- 📊 Pantalla de historial y tendencias semanales: `HistoryScreen`.
- ⚙️ Pantalla de configuración completa con toggles y objetivos: `SettingsScreen`.
- 🎨 Iconos outlined modernos de Material Icons Extended en sustitución de todos los emojis.

### Modificado
- 🏷️ Renombrado integral del proyecto a **TimeLens**:
  - Package migrado a `com.timelens.app`.
  - Base de datos Room renombrada a `TimeLensDatabase` (`timelens_db`).
  - Application class renombrada a `TimeLensApp`.
  - Tema renombrado a `TimeLensTheme`.
  - Gradle `namespace` y `applicationId` actualizados a `com.timelens.app`.
  - Repositorio remoto actualizado a `TimeLens.git`.

---

## [0.1.0] — 2026-09-25

### Agregado
- 🏗️ Estructura inicial con Clean Architecture (data, domain, presentation).
- 📱 Dashboard visual con datos demostrativos en Compose.
- 📄 Documentación inicial (`README.md`, `SETUP.md`, `ARCHITECTURE.md`, `ROADMAP.md`, `CONTRIBUTING.md`).

---

## Versionado

Este proyecto usa [Semantic Versioning](https://semver.org/):
- **MAJOR** — Cambios incompatibles (ej: rediseño completo)
- **MINOR** — Nueva funcionalidad retrocompatible
- **PATCH** — Corrección de bugs

---

*Documento actualizado: 25 de septiembre de 2026*
