# Family Control: шаг 1

> Это исходный проект/прототип, а не готовая сертифицированная система родительского контроля. Android/Firebase требуют реальных пользовательских разрешений и настройки собственного Firebase-проекта. Перед использованием проверьте каждую функцию на отдельном тестовом устройстве.

Многомодульный каркас Android-приложения:

- `:core` — Firebase, Hilt, криптография, SQLCipher/Room, модели привязки.
- `:child` — анонимная учётная запись, QR-код привязки, постоянное уведомление.
- `:parent` — вход родителя и сканирование QR-кода.

## Создание проекта в Firebase

1. Создайте один Firebase-проект.
2. Включите Authentication -> Sign-in method -> Email/Password для родителя.
3. Включите Authentication -> Sign-in method -> Anonymous для ребёнка.
4. Создайте Android-приложения Firebase:
   - package name child: `ru.family.control.child`;
   - package name parent: `ru.family.control.parent`.
5. Скачайте два файла `google-services.json` и положите их как:
   - `child/google-services.json`;
   - `parent/google-services.json`.
6. Включите Firestore в production mode и опубликуйте `firestore.rules` из корня проекта.

Файлы `google-services.json` намеренно не коммитятся. Не храните сервисные ключи в APK.

## Сборка

Нужны JDK 17 или 21 и Android SDK Platform 34. Firebase-конфиги включают облачную функциональность, но не нужны для локальной компиляции:
`child/google-services.json` и `parent/google-services.json`. Откройте корень проекта в Android Studio:

```text
File -> Open -> /root/copilot-worktrees/family-control
```

Извлеките ZIP в папку, затем откройте в Android Studio папку `family-control` (внутри неё лежит `settings.gradle.kts`). Android Studio может показать установщик SDK Platform 34; примите установку и дождитесь Gradle Sync.

Сборка APK:

```bash
./build-apks.sh
```

Файлы будут здесь:

```text
child/build/outputs/apk/debug/child-debug.apk
parent/build/outputs/apk/debug/parent-debug.apk
```

Также можно собрать на GitHub: загрузите проект в репозиторий и запустите workflow **Android APKs** в разделе **Actions**. APK будут доступны в workflow artifact `family-control-debug-apks`.

Скрипт завершится с точным сообщением, если нет SDK 34. Без Firebase-конфигов debug APK собирается с безопасной placeholder-конфигурацией и покажет, что облачная синхронизация не настроена.

## Проверка привязки

1. Установите debug APK child на телефон ребёнка.
2. Запустите child-приложение. Разрешите постоянное уведомление на Android 13+.
3. Убедитесь, что появляется уведомление **«Телефон под родительским контролем»**.
4. На телефоне родителя запустите parent-приложение.
5. Зарегистрируйте родителя в Firebase Authentication или войдите по email/password.
6. Дайте приложению разрешение Camera и отсканируйте QR.
7. В Firestore должны появиться `pairingRequests/{deviceId}` и привязка в
   `parents/{parentUid}/children/{deviceId}` и `devices/{deviceId}`.

## Безопасность

- Room хранит события через SQLCipher.
- Ключ базы хранится в зашифрованном виде через Android Keystore.
- QR не содержит Firebase-токенов, кода доступа родителя или паролей.
- Pairing-код живёт 10 минут.
- Firestore rules запрещают чтение данных без совпадения `parentUid` или `childUid`.
- Данные ребёнка должны отправляться только в его зашифрованные поля и аудиру.

# Шаг 2: геолокация и геозоны

## Добавленные файлы

```text
core/src/main/kotlin/ru/family/control/core/location/
  GeofenceDao.kt
  GeofenceEntity.kt
  LocationPointDao.kt
  LocationPointEntity.kt
child/src/main/kotlin/ru/family/control/child/location/
  GeofenceBroadcastReceiver.kt
  LocationForegroundService.kt
  LocationRepository.kt
  LocationViewModel.kt
```

## Формат геозон в Firestore

Создавайте документы в подколлекции привязанного устройства:

```text
devices/{deviceId}/geofences/{geofenceId}
```

Поле документа:

```text
name: "Дом"
latitude: 55.7558
longitude: 37.6173
radiusMeters: 150
enabled: true
```

Аналогично создаются геозоны «Школа» и «Секция».

Точки маршрута записываются в:

```text
devices/{deviceId}/locations/{locationId}
```

SOS записывается в:

```text
devices/{deviceId}/events/{eventId}
```

Геозонные входы/выходы записываются в тот же `events` журнал с типом
`GEOFENCE_ENTER`, `GEOFENCE_EXIT` или `GEOFENCE_DWELL`.

## Проверка

1. Установите новый debug APK child.
2. Разрешите `Точное местоположение`, затем Android-фоновое местоположение через настройки приложения.
3. Подтвердите постоянное уведомление геолокации.
4. Создайте геозону в Firestore рядом с устройством.
5. При входе/выходе проверьте документ в `devices/{deviceId}/events`.
6. Нажмите SOS в приложении child и проверьте `type: "SOS"`.
7. Проверьте маршрут в `devices/{deviceId}/locations`.

## Типичные ошибки

- **Нет обновлений в фоне**: проверьте разрешение фонового местоположения и исключение из оптимизации батареи.
- **Geofencing не приходит**: проверьте точное разрешение, включенный GPS и Play Services.
- **`SecurityException`**: разрешения запрошены не до запуска сервиса.
- **События не сохраняются**: проверьте Firestore rules и наличие привязанного `deviceId`.
- **Нет геозоны на Xiaomi/Samsung**: проверьте автозапуск и ограниченный режим энергопотребления конкретного производителя.

# Шаг 3: экранное время и блокировка приложений

## Добавленные файлы

```text
core/src/main/kotlin/ru/family/control/core/policy/
  AppPolicyDao.kt
  AppPolicyEntity.kt
  ControlScheduleDao.kt
  ControlScheduleEntity.kt
core/src/main/kotlin/ru/family/control/core/usage/
  AppUsageDao.kt
  AppUsageEntity.kt
child/src/main/kotlin/ru/family/control/child/policy/
  AppControlForegroundService.kt
  ControlAccessibilityService.kt
  ScreenTimeRepository.kt
child/src/main/res/xml/control_accessibility.xml
```

Добавлены разрешения:

- `PACKAGE_USAGE_STATS` — только специальная настройка Android.
- `SYSTEM_ALERT_WINDOW` — системный оверлей блокировки.
- привязка Accessibility-сервиса в манифесте.
- `specialUse` foreground-сервис для контроля экранного времени.

## Формат конфигурации в Firestore

Политика одного приложения:

```text
devices/{deviceId}/appPolicies/{packageName}
  packageName: "com.example.game"
  mode: "limited" // block | limited | allow
  dailyLimitMinutes: 60
  extraMinutesAllowed: 0
  updatedAtMillis: 1700000000000
```

Расписание:

```text
devices/{deviceId}/schedules/{scheduleId}
  name: "Сон"
  startMinute: 1320
  endMinute: 420
  daysMask: 127
  mode: "block"
  enabled: true
```

Статистика собирается в:

```text
devices/{deviceId}/usage/{dayMillis_packageName}
```

Запрос дополнительного времени создаётся в:

```text
devices/{deviceId}/events/{eventId}
  type: "EXTRA_TIME_REQUEST"
  packageName: "..."
  minutes: 15
  status: "pending"
```

## Проверка

1. Установите новый APK child.
2. В кнопке «Разрешить доступ к экранному времени» включите доступ для приложения.
3. В настройках оверлея разрешите показ поверх других приложений.
4. В Android Accessibility включите сервис `ControlAccessibilityService`.
5. Создайте документ политики приложения и запишите реальный `packageName`.
6. Откройте заблокированное приложение. Оно должно перейти на главный экран и показать оверлей.
7. Нажмите «Попросить ещё время» и проверьте событие в Firestore.
8. Проверьте набор файлов статистики и обновление раз в 15 минут.

## Типичные ошибки

- Нет статистики: доступ к Usage Stats не включён вручную для APK.
- Оверлей не показывается: не выдано `SYSTEM_ALERT_WINDOW`, проверьте Settings.
- Accessibility не блокирует: проверьте включённую службу и параметры конфигурации.
- Приложение снова запускается: проверьте лимит, schedule и права родителя в Firestore.
- Xiaomi/Samsung не сохраняет состояние: отключите оптимизацию батареи и включите автозапуск для APK.

# Шаг 4: уведомления, звонки и SMS

## Добавленные файлы

```text
core/src/main/kotlin/ru/family/control/core/communications/
  CommunicationDao.kt
  CommunicationEntity.kt
child/src/main/kotlin/ru/family/control/child/communications/
  CommunicationForegroundService.kt
  CommunicationRepository.kt
  FamilyNotificationListenerService.kt
  SmsBroadcastReceiver.kt
  CallStateReceiver.kt
```

Добавлены системные разрешения для журналов связи:

- `READ_SMS`, `RECEIVE_SMS`
- `READ_CALL_LOG`
- `READ_PHONE_STATE`
- `READ_CONTACTS`
- привязка `NotificationListenerService`
- специальный foreground-сервис для фоновой синхронизации

Android предоставляет журнал звонков и SMS только после явного системного разрешения. Для обычной несовершеннолетней семьи это должно быть показано ребёнку и согласовано с ним.

## Настройка фильтра уведомлений

Создайте в Firestore:

```text
devices/{deviceId}/settings/notifications
  messengerPackages:
    - "com.whatsapp"
    - "org.telegram.messenger"
    - "com.viber.voip"
    - "com.facebook.orca"
  keywords:
    - "адрес"
    - "встреча"
    - "пароль"
```

События записываются в:

```text
devices/{deviceId}/communications/{eventId}
```

Телефонные номера сохраняются только как SHA-256 хеш для журналов и оповещений. Родитель может настроить ключевые слова через документ `notifications`.

## Проверка

1. Установите новый APK.
2. В разделе «Разрешить журнал звонков и SMS» выдайте системные разрешения.
3. В настройках Android включите службу `FamilyNotificationListenerService`.
4. Отправьте тестовое SMS на телефон ребёнка.
5. Совершите тестовый входящий звонок с номера вне контактов.
6. Проверьте новые документы `SMS_*`, `CALL_*`, `UNKNOWN_CALL` в Firestore.
7. Отправьте уведомление из одного из указанных мессенджеров.
8. Проверьте поле `keywordMatch` при совпадении ключевого слова.

## Типичные ошибки

- Нет SMS-событий: проверьте разрешения `READ_SMS` и `RECEIVE_SMS`, а также системную inbox-защиту производителя.
- Нет звонков: проверьте `READ_CALL_LOG` и `READ_PHONE_STATE`.
- Не определяется неизвестный номер: проверьте `READ_CONTACTS` и телефонную книгу.
- NotificationListener не работает: его нужно включить вручную в настройках Android.
- Брандмауэр производителя остановил фоновую синхронизацию: проверьте автозапуск и исключение батареи.
- События дублируются: синхронизация заменяет документы с детерминированным `sms_` или `call_` ID.

# Шаг 5: локальный VPN-фильтр DNS

## Добавленные файлы

```text
core/src/main/kotlin/ru/family/control/core/network/
  DnsDomainDao.kt
  DnsDomainEntity.kt
  DnsPolicyDao.kt
  DnsPolicyEntity.kt
child/src/main/kotlin/ru/family/control/child/network/
  DnsPacket.kt
  DnsPolicyRepository.kt
  FamilyVpnService.kt
```

Добавлены:

- VPN-разрешение системы через `VpnService.prepare()`.
- Сервис `FamilyVpnService`, который создаёт локальный TUN-интерфейс.
- `addDnsServer("10.0.0.2")` и перехват DNS-запросов на UDP/53.
- Переадресация разрешённых DNS-запросов на `1.1.1.1`.
- NXDOMAIN-блокировка для доменов из Firestore.
- Журнал доменов в Room и Firestore.
- `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` для Android 14.

## Формат DNS-политики

Для одного домена или поддоменов:

```text
devices/{deviceId}/dnsPolicies/{policyId}
  domain: "example.com"
  mode: "block"
  category: "adult"
  updatedAtMillis: 1700000000000
```

Правило блокирует:

- точный домен `example.com`;
- все поддомены `*.example.com`.

Журнал запросов:

```text
devices/{deviceId}/dnsJournal/{eventId}
  domain: "example.com"
  blocked: true
  category: "adult"
  recordedAtMillis: 1700000000000
```

## Проверка

1. Установите новый APK.
2. Нажмите «Включить DNS-фильтр».
3. Подтвердите системный диалог Android VPN.
4. Проверьте постоянное уведомление «DNS-фильтр интернета активен».
5. Создайте документ с заблокированным доменом.
6. В браузере откройте этот домен и его поддомен.
7. Проверьте документ в `dnsJournal` и значение `blocked: true`.
8. Проверьте разрешённый домен через обычную страницу и `blocked: false`.
9. Нажмите «Остановить DNS-фильтр» или отключите VPN в системных настройках.

## Ограничения реализации

Текущий VPN перехватывает и проксирует только DNS-пакеты. Это локальный DNS-фильтр, не прокси всего веб-трафика и не TLS MITM. Он не расшифровывает приложения и не блокирует прямые IP-подключения вне DNS.

## Типичные ошибки

- Системный диалог не появляется: проверьте `BIND_VPN_SERVICE` и сервис в манифесте.
- Android показывает «Не удалось подключиться»: проверьте правомочность `VpnService.prepare()` и наличие системного разрешения VPN.
- Домен не блокируется: проверьте запись `domain`, `mode: "block"` и обновление слушателя.
- DNS не работает после смены сети: перезапустите VPN-сервис.
- Нет записей журнала: проверьте правило `dnsJournal` в Firestore и привязку устройства.
- Xiaomi/Samsung остановили VPN: отключите оптимизацию батареи и проверьте автозапуск.

# Шаг 6: удалённые команды, камера, микрофон и экран

## Добавленные файлы

```text
child/src/main/kotlin/ru/family/control/child/commands/
  CameraCaptureService.kt
  ChildFirebaseMessagingService.kt
  MediaProjectionConsentActivity.kt
  MicrophoneCaptureService.kt
  RemoteCaptureConsentActivity.kt
  RemoteCommandDispatcher.kt
  RemoteCommandRepository.kt
  ScreenCaptureService.kt
child/src/main/kotlin/ru/family/control/child/device/
  FamilyDeviceAdminReceiver.kt
child/src/main/res/xml/device_admin.xml
```

Добавлены зависимости CameraX и Firebase Storage. В манифест добавлены:

- `CAMERA`
- `RECORD_AUDIO`
- `FOREGROUND_SERVICE_CAMERA`
- `FOREGROUND_SERVICE_MICROPHONE`
- `FOREGROUND_SERVICE_MEDIA_PROJECTION`
- MediaProjection activity и сервис
- FCM messaging service

## Формат команды в Firestore

Родительский сервер или доверенная Cloud Function создаёт документ:

```text
devices/{deviceId}/commands/{commandId}
  type: "LOCK_SCREEN"
  deviceId: "{deviceId}"
  childUid: "{childUid}"
  parentUid: "{parentUid}"
  status: "pending"
  durationSeconds: 15
  nonce: "{random-uuid}"
  requestedAtMillis: 1700000000000
```

Поддерживаемые типы: `LOCK_SCREEN`, `RING`, `SHOW_LOCATION`, `PAUSE_INTERNET`, `REQUEST_CAMERA`, `REQUEST_MICROPHONE`, `SCREENSHOT`, `SCREEN_STREAM`.

Для FCM доверенная Cloud Function отправляет `commandId` и `deviceId` в `data`. Ребёнок валидирует:

- привязку `deviceId`;
- совпадение `childUid`;
- совпадение `parentUid` в устройстве;
- статус `pending`;
- наличие nonce/имени команды.

После исполнения статус меняется на `completed`, а поле `result` содержит результат.

## Пример Cloud Function

```javascript
const admin = require("firebase-admin");

exports.sendChildCommand = onCall(async (request) => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Login required");

  const { deviceId, commandId } = request.data;
  const device = await db.doc(`devices/${deviceId}`).get();
  if (!device.exists || device.get("parentUid") !== request.auth.uid) {
    throw new HttpsError("permission-denied", "Not your child");
  }

  await admin.messaging().send({
    token: device.get("fcmToken"),
    data: { deviceId, commandId },
    android: { priority: "high" }
  });
});
```

## Проверка

1. Установите debug APK child и войдите в привязанный аккаунт.
2. Проверьте сохранённый `fcmToken` в `devices/{deviceId}`.
3. Подключите Device Admin через кнопку в приложении.
4. Создайте документ `LOCK_SCREEN` через Cloud Function или Firebase Admin.
5. Проверьте блокировку экрана и результат в документе команды.
6. Для `RING` проверьте громкий звуковой сигнал и завершение через `durationSeconds`.
7. Для `REQUEST_CAMERA` подтвердите системный диалог камеры. Фото появится в Firebase Storage.
8. Для `REQUEST_MICROPHONE` подтвердите запись и проверьте M4A-файл.
9. Для `SCREENSHOT` подтвердите системный запрос MediaProjection.
10. Для `SCREEN_STREAM` снимки будут загружаться примерно раз в 800 мс на время команды.

## Ограничения согласия и приватности

Команды камеры, микрофона и экрана не запускаются молча: Android показывает системный диалог соответствующего разрешения или MediaProjection. Остановите и удалите клипы/кадры после проверки.

Экранная трансляция реализована как кадры в Firebase Storage, не как реальное время WebRTC. Для настоящей трансляции в реальном времени нужен отдельный WebRTC-сигналинг и TURN-сервер.

## Типичные ошибки

- Нет FCM-сообщений: проверьте `fcmToken`, сообщения подписки и серверный Admin SDK.
- Команда игнорируется: проверьте статус `pending`, `childUid`, `parentUid` и привязку.
- Камера не запускается: проверьте системное разрешение и активацию камеры.
- Микрофон молчит: проверьте `RECORD_AUDIO`, а также наличие микрофона в эмуляторе.
- Блокировка не работает: активируйте Device Admin или установите приложение как Device Owner через adb.
- MediaProjection не открывается на Android 14: проверьте foreground тип `mediaProjection` и FGS разрешение.
- `SecurityException` в CameraX: проверьте разрешение перед запуском сервиса.

# Шаг 7: родительский дашборд и push-тревоги

## Добавленные файлы

```text
parent/src/main/kotlin/ru/family/control/parent/
  MainActivity.kt
  ParentFirebaseMessagingService.kt
  ParentRepository.kt
  ParentViewModel.kt
functions/
  index.js
  package.json
firebase.json
storage.rules
```

Родительское приложение получает вход Email/Password, QR-привязку, список устройств, live-карту с маршрутом, экранное время, ленту событий, лимиты приложений, DNS-политики и удалённые команды.

## Развертывание Firebase

```bash
cd functions
npm install
cd ..
firebase login
firebase use <project-id>
firebase deploy --only firestore:rules,storage:rules,functions
```

Перед развертыванием Functions проверьте тариф Billing/Blaze. Push-токены сохраняются в `devices/{deviceId}/fcmToken` для ребёнка и `parents/{parentUid}/fcmToken` для родителя.

## Push-тревоги

Cloud Function `onChildEvent` отправляет родителю уведомления для `SOS`, входа/выхода геозоны, установки типа `NEW_APP` и запроса дополнительного времени.

Cloud Function `onCommunication` отправляет уведомление о звонке/SMS с неизвестного номера и о ключевом слове в уведомлении мессенджера.

Cloud Function `sendChildCommand` проверяет `request.auth.uid == device.parentUid`, статус `pending` и отправляет FCM `data.commandId`/`data.deviceId`.

## Проверка

1. Разверните functions и правила.
2. Установите оба APK.
3. Войдите родителем и привяжите QR-код ребёнка.
4. Проверьте deviceId в списке родительского приложения.
5. Создайте точку в `devices/{deviceId}/locations`.
6. Проверьте карту и маршрут в родительском приложении.
7. Сохраните лимит приложения через родительский экран.
8. Создайте событие `SOS` и проверьте push родителю.
9. Создайте `EXTRA_TIME_REQUEST` и подтвердите его в ленте родителя.
10. Нажмите удалённую команду и проверьте FCM и статус команды.

## Типичные ошибки

- Родитель не видит устройство: проверьте `parents/{uid}/children/{deviceId}`.
- Карта не отображается: проверьте доступ к OpenStreetMap и Leaflet.
- Нет push родителю: проверьте токен и разрешение уведомлений.
- Нет ключевого слова: проверьте `devices/{deviceId}/settings/notifications`.
- Команда не отправляется: проверьте `fcmToken`, `parentUid`, статус `pending` и Cloud Function.
- Firebase Storage недоступен: проверьте billing, Storage rules и bucket проекта.
