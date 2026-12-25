const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const CUSTOMER_UID = "customer_123";
const RIDER_UID = "rider_456";
const STRANGER_UID = "stranger_789";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write riders or orders", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("riders").where("active", "==", true).get());
  await assertFails(unauthDb.collection("orders").where("customerId", "==", CUSTOMER_UID).get());
  await assertFails(
    unauthDb.collection("riders").doc("rider_1").set({
      ownerId: RIDER_UID,
      name: "Rider 1",
      whatsapp: "923001234567",
      available: true,
      active: true,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Rider registration, live GPS update, and ownership isolation", async () => {
  const riderDb = testEnv.authenticatedContext(RIDER_UID).firestore();
  const customerDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Valid rider create (no @DocumentId `id` field)
  await assertSucceeds(
    riderDb.collection("riders").doc("rider_1").set({
      ownerId: RIDER_UID,
      name: "Rider 1",
      whatsapp: "923001234567",
      available: true,
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject ghost field on create
  await assertFails(
    riderDb.collection("riders").doc("rider_2").set({
      id: "rider_2",
      ownerId: RIDER_UID,
      name: "Rider 2",
      whatsapp: "923001234567",
      available: true,
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Owner pushes live GPS update
  await assertSucceeds(
    riderDb.collection("riders").doc("rider_1").update({
      latitude: 31.5204,
      longitude: 74.3587,
      lastUpdated: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
      available: true,
    })
  );

  // Reject invalid latitude
  await assertFails(
    riderDb.collection("riders").doc("rider_1").update({
      latitude: 120.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    riderDb.collection("riders").doc("rider_1").update({
      latitude: 31.5204,
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Customer can list active riders (matches Kotlin query)
  await assertSucceeds(
    customerDb.collection("riders").where("active", "==", true).get()
  );

  // Unfiltered rider list fails
  await assertFails(customerDb.collection("riders").get());

  // Customer cannot hijack or overwrite another user's rider slot
  await assertFails(
    customerDb.collection("riders").doc("rider_1").update({
      whatsapp: "923119999999",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(customerDb.collection("riders").doc("rider_1").delete());
});

test("Order lifecycle, status transitions, terminal locking, and PII isolation", async () => {
  const customerDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const riderDb = testEnv.authenticatedContext(RIDER_UID).firestore();
  const strangerDb = testEnv.authenticatedContext(STRANGER_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Valid customer order create
  await assertSucceeds(
    customerDb.collection("orders").doc("order_1").set({
      customerId: CUSTOMER_UID,
      customerName: "Ayesha Khan",
      phone: "03001234567",
      address: "House 14, Block B, MOJ Colony",
      food: "2x Chicken Biryani, 1x Raita",
      total: 1250.0,
      riderId: "rider_1",
      riderName: "Rider 1",
      riderOwnerId: RIDER_UID,
      status: "New Order",
      customerLat: 31.521,
      customerLng: 74.359,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Customer cannot forge order with someone else's customerId or pre-delivered status
  await assertFails(
    customerDb.collection("orders").doc("order_2").set({
      customerId: STRANGER_UID,
      customerName: "Fake",
      phone: "03001234567",
      address: "Street 1, MOJ",
      food: "Burger",
      total: 500.0,
      riderId: "rider_1",
      riderName: "Rider 1",
      status: "New Order",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    customerDb.collection("orders").doc("order_3").set({
      customerId: CUSTOMER_UID,
      customerName: "Ayesha",
      phone: "03001234567",
      address: "Street 1, MOJ",
      food: "Burger",
      total: 500.0,
      riderId: "rider_1",
      riderName: "Rider 1",
      status: "Delivered",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Filtered Kotlin queries succeed
  await assertSucceeds(
    customerDb.collection("orders").where("customerId", "==", CUSTOMER_UID).get()
  );
  await assertSucceeds(
    riderDb.collection("orders").where("riderOwnerId", "==", RIDER_UID).get()
  );

  // Unfiltered query rejected
  await assertFails(customerDb.collection("orders").get());

  // Stranger cannot read customer PII or modify order
  await assertFails(strangerDb.collection("orders").doc("order_1").get());
  await assertFails(
    strangerDb.collection("orders").doc("order_1").update({
      status: "Delivered",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Assigned rider advances status: New Order -> Accepted -> On the Way -> Delivered
  await assertSucceeds(
    riderDb.collection("orders").doc("order_1").update({
      status: "Accepted",
      updatedAt: new Date(Date.now() - 5000),
    })
  );

  // Rider cannot tamper with total or address
  await assertFails(
    riderDb.collection("orders").doc("order_1").update({
      total: 100.0,
      updatedAt: new Date(Date.now() - 4000),
    })
  );

  // Customer cannot cancel once Accepted
  await assertFails(
    customerDb.collection("orders").doc("order_1").update({
      status: "Cancelled",
      updatedAt: new Date(Date.now() - 3500),
    })
  );

  await assertSucceeds(
    riderDb.collection("orders").doc("order_1").update({
      status: "On the Way",
      updatedAt: new Date(Date.now() - 3000),
    })
  );

  await assertSucceeds(
    riderDb.collection("orders").doc("order_1").update({
      status: "Delivered",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal state lock: Delivered order cannot be reopened
  await assertFails(
    riderDb.collection("orders").doc("order_1").update({
      status: "On the Way",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Customer can cancel their own New Order", async () => {
  const customerDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    customerDb.collection("orders").doc("order_cancel").set({
      customerId: CUSTOMER_UID,
      customerName: "Bilal",
      phone: "03121234567",
      address: "Workshop Road, MOJ",
      food: "1x Karahi",
      total: 1800,
      riderId: "rider_2",
      riderName: "Rider 2",
      status: "New Order",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    customerDb.collection("orders").doc("order_cancel").update({
      status: "Cancelled",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal lock prevents updating after Cancelled
  await assertFails(
    customerDb.collection("orders").doc("order_cancel").update({
      status: "New Order",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
