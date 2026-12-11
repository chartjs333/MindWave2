# Восстановление оригинального Android APK v1.6

Источник: `EEG_Journal_MindWave_2_v1.6.apk`, созданный в этой беседе. 
APK SHA-256: `f4416fd4bf5569476c89be5e4bf040b364b05eb7eafe3b678fc08d21148236f0`.
`classes.dex` SHA-256: `e615ab8ef6268d96c29792278781010ec8ba51712101b2754ce7fdc9781ac720`.
Размер APK: 438908 байт. DEX: 425828 байт, 286 определений классов, 3832 строковых идентификатора.

## Что действительно найдено
APK содержит AndroidManifest.xml, classes.dex и три XML drawable.
Пространство имён основных классов: `org.eegjournal.mobile`.

Основные DEX-классы:
```
Analysis
ArtifactView
AutoPlot
BandView
Comparison
Controls
DayPanel
Decoder
Fourier
Headset
JournalActivity
MarkerPicker
Markers
PatientMenu
PatientTag
Patients
Plot
Recorder
ReportZip
Research
SelectionPlot
Session
SpectrumCard
SpectrumPlot
StreamService
StudyCanvas
StudyData
StudyPanel
StudyReport
StudyStats
TraceView
TrendView
AcfChart
AutoAnalysis
CompareActivity
DistributionView
MainActivity
StudyChart
```

## Ограничение
Это проверенная инвентаризация DEX, **не восстановленные Java-исходники**. 
Исходный Android-проект в корне репозитория является новой независимой реализацией 
(`org.mindwave.journal`) и пока НЕ заменяет v1.6. Не переносить поверх рабочей установки до проверки.

## Дальнейший воспроизводимый процесс
1. Получить оригинальный APK по имени `EEG_Journal_MindWave_2_v1.6.apk` из файлов беседы.
2. Проверить SHA-256 перед анализом.
3. Открыть его локально с jadx-gui или выполнить `jadx -d recovered-src EEG_Journal_MindWave_2_v1.6.apk`.
4. Сохранить декомпилированный код и ресурсы в отдельной ветке либо `recovery/v1.6/`.
5. Проверить AndroidManifest, пересобрать проект и сопоставить работу Bluetooth, CSV, маркеров, пациентов, анализа и экспорта с оригиналом.
6. Только после тестов объединять с новой функцией AR(p) по маркерам.

**Важно:** оригинальный ключ подписи не извлекается из APK. Подписать обновление той же подписью без приватного ключа нельзя. 
Не загружать в публичный репозиторий персональные данные или исследования пациентов.
