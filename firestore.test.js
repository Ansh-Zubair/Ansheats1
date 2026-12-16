const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const CUSTOMER_UID = "customer_101";
const PARTNER_UID = "partner_202";
const DRIVER_UID = "driver_303";
const OTHER_UID = "other_999";
const ADMIN_UID = "admin_001";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const pastDate = (ms = 5000) => new Date(Date.now() - ms);
const futureDate = () => new Date(Date.now() + 60000);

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

test("Unauthenticated reads and writes are denied across collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(CUSTOMER_UID).get());
  await assertFails(unauth.collection("restaurants").where("kycStatus", "==", "APPROVED").get());
  await assertFails(unauth.collection("orders").where("customerUid", "==", CUSTOMER_UID).get());
  await assertFails(
    unauth.collection("supportTickets").doc("t1").set({
      userUid: CUSTOMER_UID,
      userName: "Ansh",
      appRole: "CUSTOMER",
      subject: "Help",
      message: "Test",
      status: "OPEN",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("User profile isolation, role escalation prevention, and ghost field rejection", async () => {
  const custDb = testEnv.authenticatedContext(CUSTOMER_UID, { email: "cust@example.com", email_verified: true }).firestore();
  const otherDb = testEnv.authenticatedContext(OTHER_UID).firestore();

  // Create own user profile (walletBalance must start at 0, role cannot be ADMIN)
  await assertSucceeds(
    custDb.collection("users").doc(CUSTOMER_UID).set({
      userId: CUSTOMER_UID,
      email: "cust@example.com",
      displayName: "Ansh Customer",
      phone: "+919876543210",
      role: "CUSTOMER",
      walletBalance: 0,
      language: "en",
      accountStatus: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    })
  );

  // Reject self-assigning ADMIN role on create
  await assertFails(
    otherDb.collection("users").doc(OTHER_UID).set({
      userId: OTHER_UID,
      email: "bad@example.com",
      displayName: "Hacker",
      role: "ADMIN",
      walletBalance: 0,
      language: "en",
      accountStatus: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    })
  );

  // Reject shadow/ghost field
  await assertFails(
    custDb.collection("users").doc(CUSTOMER_UID).update({
      displayName: "Ansh Updated",
      isAdmin: true,
      updatedAt: pastDate(1000),
    })
  );

  // Reject cross-user read and unfiltered list
  await assertFails(otherDb.collection("users").doc(CUSTOMER_UID).get());
  await assertFails(otherDb.collection("users").get());

  // Valid partial update succeeds
  await assertSucceeds(
    custDb.collection("users").doc(CUSTOMER_UID).update({
      language: "hi",
      updatedAt: pastDate(1000),
    })
  );
});

test("Restaurant KYC creation, menu items, and Admin approval flow", async () => {
  const partnerDb = testEnv.authenticatedContext(PARTNER_UID, { email: "chef@example.com", email_verified: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: "ajexo471@gmail.com", email_verified: true }).firestore();
  const custDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();

  await assertSucceeds(
    partnerDb.collection("restaurants").doc("rest_1").set({
      ownerUid: PARTNER_UID,
      name: "Spice Courtyard",
      cuisine: "North Indian, Biryani",
      description: "Freshly cooked curries",
      address: "Sector 17, Chandigarh",
      lat: 30.7333,
      lng: 76.7794,
      phone: "+919811122233",
      virtualNumber: "+91 44 4812 9101",
      kycPan: "ABCDE1234F",
      kycFssai: "12123456000123",
      kycGstin: "",
      kycBankAccount: "1234567890",
      kycIfsc: "HDFC0001234",
      kycShopPhotoUri: "content://media/picker/1",
      kycStatus: "PENDING",
      openStatus: true,
      rating: 4.5,
      prepTimeMins: 25,
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    })
  );

  // Partner cannot self-approve KYC
  await assertFails(
    partnerDb.collection("restaurants").doc("rest_1").update({
      kycStatus: "APPROVED",
      updatedAt: pastDate(1000),
    })
  );

  // Admin approves KYC
  await assertSucceeds(
    adminDb.collection("restaurants").doc("rest_1").update({
      kycStatus: "APPROVED",
      updatedAt: pastDate(1000),
    })
  );

  // Partner adds menu item
  await assertSucceeds(
    partnerDb.collection("restaurants").doc("rest_1").collection("menuItems").doc("dish_1").set({
      ownerUid: PARTNER_UID,
      restaurantId: "rest_1",
      name: "Paneer Tikka",
      description: "Char-grilled cottage cheese",
      category: "Starters",
      price: 260,
      veg: true,
      available: true,
      prepMins: 15,
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );

  // Customer filtered query succeeds; unfiltered query fails
  await assertSucceeds(custDb.collection("restaurants").where("kycStatus", "==", "APPROVED").get());
  await assertFails(custDb.collection("restaurants").get());
  await assertSucceeds(
    custDb.collection("restaurants").doc("rest_1").collection("menuItems").where("available", "==", true).get()
  );
});

test("Order lifecycle, driver claim, Pickup OTP, live GPS update, and terminal lock", async () => {
  const custDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const partnerDb = testEnv.authenticatedContext(PARTNER_UID).firestore();
  const driverDb = testEnv.authenticatedContext(DRIVER_UID).firestore();
  const otherDb = testEnv.authenticatedContext(OTHER_UID).firestore();

  await assertSucceeds(
    custDb.collection("orders").doc("ord_1").set({
      customerUid: CUSTOMER_UID,
      restaurantId: "rest_1",
      restaurantOwnerUid: PARTNER_UID,
      restaurantName: "Spice Courtyard",
      restaurantAddress: "Sector 17",
      restaurantLat: 30.7333,
      restaurantLng: 76.7794,
      restaurantVirtualPhone: "+91 44 4812 9101",
      driverUid: "",
      driverName: "",
      driverVirtualPhone: "",
      customerName: "Ansh",
      customerAddress: "Sector 22",
      customerLat: 30.7300,
      customerLng: 76.7700,
      customerVirtualPhone: "+91 22 6190 4411",
      itemsSummary: "1x Paneer Tikka",
      itemTotal: 260,
      platformFee: 9,
      supplyFee: 12,
      donateFee: 3,
      distanceKm: 1.5,
      deliveryFee: 0,
      nightFareBonus: 0,
      kmBonus: 10,
      grandTotal: 284,
      paymentMethod: "ONLINE_MANUAL",
      paymentStatus: "PENDING_VERIFICATION",
      utrReference: "429100881234",
      status: "PLACED",
      pickupOtp: "4821",
      riderLat: 30.7333,
      riderLng: 76.7794,
      riderHeading: 0,
      drivingMode: "GPS",
      timeline: [{ status: "PLACED", label: "Order Placed", timeEpochMs: Date.now() - 5000 }],
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );

  // Partner accepts & marks ready
  await assertSucceeds(
    partnerDb.collection("orders").doc("ord_1").update({
      status: "READY_FOR_PICKUP",
      updatedAt: pastDate(2000),
    })
  );

  // Driver queries available orders & claims
  await assertSucceeds(
    driverDb.collection("orders").where("driverUid", "==", "").where("status", "in", ["ACCEPTED", "PREPARING", "READY_FOR_PICKUP"]).get()
  );
  await assertSucceeds(
    driverDb.collection("orders").doc("ord_1").update({
      driverUid: DRIVER_UID,
      driverName: "Vikram Rider",
      driverVirtualPhone: "+91 80 4120 7722",
      status: "DRIVER_ASSIGNED",
      updatedAt: pastDate(1000),
    })
  );

  // Unrelated user cannot read or tamper with the order
  await assertFails(otherDb.collection("orders").doc("ord_1").get());
  await assertFails(otherDb.collection("orders").doc("ord_1").update({ status: "DELIVERED", updatedAt: pastDate(500) }));

  // Driver updates live GPS & delivers
  await assertSucceeds(
    driverDb.collection("orders").doc("ord_1").update({
      status: "ON_THE_WAY",
      riderLat: 30.7315,
      riderLng: 76.7740,
      riderHeading: 135,
      drivingMode: "MANUAL_BIKE",
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    driverDb.collection("orders").doc("ord_1").update({
      status: "DELIVERED",
      updatedAt: pastDate(200),
    })
  );

  // Terminal state lock: non-admin cannot mutate DELIVERED order
  await assertFails(
    driverDb.collection("orders").doc("ord_1").update({
      status: "ON_THE_WAY",
      updatedAt: pastDate(100),
    })
  );
});

test("Future timestamps and oversized IDs are rejected", async () => {
  const custDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  await assertFails(
    custDb.collection("supportTickets").doc("t_future").set({
      userUid: CUSTOMER_UID,
      userName: "Ansh",
      appRole: "CUSTOMER",
      subject: "Future timestamp",
      message: "Test",
      status: "OPEN",
      createdAt: futureDate(),
      updatedAt: futureDate(),
    })
  );
  const longId = "a".repeat(130);
  await assertFails(custDb.collection("supportTickets").doc(longId).get());
});
