const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");

admin.initializeApp();
const db = admin.firestore();
const messaging = admin.messaging();

async function parentTokenForDevice(deviceId) {
  const device = await db.doc(`devices/${deviceId}`).get();
  if (!device.exists) return null;
  const parentUid = device.get("parentUid");
  if (!parentUid) return null;
  const parent = await db.doc(`parents/${parentUid}`).get();
  if (!parent.exists) return null;
  return parent.get("fcmToken") || null;
}

async function sendParentAlert(deviceId, title, body, data = {}) {
  const token = await parentTokenForDevice(deviceId);
  if (!token) return;
  await messaging.send({
    token,
    notification: { title, body },
    data: {
      deviceId,
      title,
      body,
      ...Object.fromEntries(
        Object.entries(data).map(([key, value]) => [key, String(value ?? "")])
      )
    },
    android: {
      priority: "high",
      notification: {
        channelId: "family_control_parent_alerts",
        defaultSound: true
      }
    }
  });
}

exports.onChildEvent = onDocumentCreated(
  "devices/{deviceId}/events/{eventId}",
  async (event) => {
    const { deviceId } = event.params;
    const data = event.data?.data() || {};
    const type = data.type || "EVENT";

    if (type === "SOS") {
      await sendParentAlert(
        deviceId,
        "SOS-тревога",
        "Ребёнок отправил сигнал SOS",
        data
      );
    } else if (type.startsWith("GEOFENCE_ENTER")) {
      await sendParentAlert(
        deviceId,
        "Геозона",
        `Ребёнок вошёл в геозону: ${data.name || data.geofenceId || ""}`,
        data
      );
    } else if (type.startsWith("GEOFENCE_EXIT")) {
      await sendParentAlert(
        deviceId,
        "Геозона",
        `Ребёнок вышел из геозоны: ${data.name || data.geofenceId || ""}`,
        data
      );
    } else if (type === "NEW_APP") {
      await sendParentAlert(
        deviceId,
        "Новое приложение",
        `Установлено приложение: ${data.packageName || ""}`,
        data
      );
    } else if (type === "EXTRA_TIME_REQUEST") {
      await sendParentAlert(
        deviceId,
        "Запрос дополнительного времени",
        `${data.packageName || "Приложение"}: запрос ${data.minutes || 15} минут`,
        data
      );
    }
  }
);

exports.onCommunication = onDocumentCreated(
  "devices/{deviceId}/communications/{communicationId}",
  async (event) => {
    const { deviceId } = event.params;
    const data = event.data?.data() || {};

    if (data.type === "UNKNOWN_CALL" || data.type === "SMS_RECEIVED" && data.isUnknownNumber) {
      await sendParentAlert(
        deviceId,
        "Неизвестный номер",
        data.type === "UNKNOWN_CALL"
          ? "Входящий звонок с неизвестного номера"
          : "Получено SMS с неизвестного номера",
        data
      );
    }

    if (data.type === "MESSENGER_NOTIFICATION" && data.keywordMatch) {
      await sendParentAlert(
        deviceId,
        "Ключевое слово в уведомлении",
        `Совпадение: ${data.keywordMatch}`,
        data
      );
    }
  }
);

exports.sendChildCommand = onCall(
  { cors: true },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required");
    }

    const deviceId = request.data.deviceId;
    const commandId = request.data.commandId;
    if (!deviceId || !commandId) {
      throw new HttpsError("invalid-argument", "deviceId and commandId are required");
    }

    const device = await db.doc(`devices/${deviceId}`).get();
    if (!device.exists || device.get("parentUid") !== request.auth.uid) {
      throw new HttpsError("permission-denied", "Device is not assigned to this parent");
    }

    const command = await db.doc(`devices/${deviceId}/commands/${commandId}`).get();
    if (!command.exists) {
      throw new HttpsError("not-found", "Command not found");
    }
    if (command.get("status") !== "pending") {
      throw new HttpsError("failed-precondition", "Command is not pending");
    }
    if (command.get("parentUid") !== request.auth.uid) {
      throw new HttpsError("permission-denied", "Wrong parent");
    }

    const token = device.get("fcmToken");
    if (!token) {
      throw new HttpsError("failed-precondition", "Child FCM token is missing");
    }

    await messaging.send({
      token,
      data: {
        commandId,
        deviceId
      },
      android: { priority: "high", ttl: 60 }
    });
    return { sent: true };
  }
);
