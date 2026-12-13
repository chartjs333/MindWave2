# Оригинальный APK EEG Journal 1.5: результат проверки

**Источник:** APK, загруженный владельцем проекта. Файл v1.6 был сохранён в ранее созданных материалах беседы. Оригинальные APK и данные пациентов не добавлены в этот публичный репозиторий.

## Проверка APK
- Оригинальный APK 1.5 SHA-256: `84fa27b9ecb20ea26e6b8dff97277ae4cc67bf391bbfb619a19f3152d92e6f50`.
- `classes.dex` SHA-256: `2697602a5cbb80c6559aa3f295a9a6b8312efd166c6a86d9332d8d840e43b9b3`.
- Android package: `org.eegjournal.mobile`; versionName `1.5`; versionCode `6`; minSdk 26, targetSdk 35.
- В DEX обнаружено 264 определения классов, 2 093 ссылки на методы. Среди них `Recorder`, `Session`, `Patients`, `Markers`, `StudyStats`, `AutoAnalysis`, `Fourier`, `CompareActivity`, `StudyPanel`, `StreamService`.
- APK 1.6 SHA-256: `f4416fd4bf5569476c89be5e4bf040b364b05eb7eafe3b678fc08d21148236f0`. В нём дополнительно присутствуют `Research` и `DayPanel`, отвечающие за дату, цель и заметки исследования.
- Оба файла подписаны одним сертификатом с отпечатком SHA-256 `B9630195A8CFA09362D9FFCFFF4B5E2F8B7C58AEFBA9612F148C995B237F82A3`.

## Форматы записи оригинальной версии 1.5

`raw.csv`:
```csv
sample_index,t_nominal_s,t_recv_s,raw_eeg,poor_signal,decode_errors,action_id,action_name,state_id,state_name,zone_occurrence,zone_id,recv_utc,segment_id
```

`markers.csv`:
```csv
event,marker_id,t_s,next_sample_index,band_packets_received,utc,color
```

События: `start`, `mark`, `undo`, `stop`. Последний `undo` должен отменять соответствующую границу **только в представлении анализа**; исходные события остаются неизменными.

`gaps.csv`:
```csv
kind,start_s,end_s,duration_s,start_utc,end_utc,next_sample_index,errors_delta,zone_occurrence,zone_id
```

`pause_events.csv`:
```csv
event,pause_id,t_s,utc,next_sample_index,band_packets_received,source_bytes,segment_id
```

Доступны также `bands.csv`, `intervals.csv`, `pauses.csv`, `session.json`, `source.bin`, `marker_comments.csv`.

## Что теперь реализовано в исходном проекте MindWave2

- `LegacySessionImporter`: импорт одного ZIP-экспорта оригинального приложения через системный выбор файла.
- Сохранение исходного ZIP **побайтно** как `original_export.zip`; нормализованные данные `raw.csv`, `markers.csv`, `segments.csv` создаются отдельно.
- Учёт `undo`, сегментов и реального времени получения отсчётов, чтобы AR/FFT не объединяли части сигнала через паузы.
- Привязка к текущему пациенту или `no patient`; разные пациенты изолированы при сравнении.
- Проверки ZIP traversal, сохранности исходного ZIP и импорта на синтетическом тестовом наборе.

## Ограничения

Импорт рассчитан на **один сеанс с raw.csv** в ZIP. Если исходный ZIP содержит сводный отчёт без сырой ЭЭГ или несколько сеансов, его нужно экспортировать иначе; приложение сообщит об ошибке. Импорт реального экспортного ZIP от физической гарнитуры ещё нужно проверить.

Декомпиляция до исходного Java-проекта и полного паритета экранов ещё не завершена. Нельзя считать новый проект полной версией 1.5/1.6 только по факту успешной сборки. Закрытого ключа подписи в APK нет: новая программа с другим package ID устанавливается отдельно.

Исходный APK 1.5 доступен пользователю и в архиве восстановления, созданном в беседе. В публичный GitHub не копировать записи ЭЭГ, реальные профили пациентов и приватные ключи.
