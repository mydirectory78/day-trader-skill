const { test, before, after, beforeEach } = require('node:test');
const fs = require('node:fs');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require('@firebase/rules-unit-testing');

const PROJECT_ID = 'nova-trade-ai-rules-test';
let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: fs.readFileSync('firestore.rules', 'utf8'),
      host: '127.0.0.1',
      port: 8085,
    },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

test('Portfolio rules enforce owner access and forbid live trading', async () => {
  const aliceDb = testEnv.authenticatedContext('alice').firestore();
  const bobDb = testEnv.authenticatedContext('bob').firestore();
  const anonDb = testEnv.unauthenticatedContext().firestore();

  await assertSucceeds(
    aliceDb.doc('users/alice/portfolios/default').set({
      userId: 'alice',
      cash: 25000,
      budget: 5000,
      maxLossPerTrade: 50,
      paperTradingEnabled: true,
      liveTradingEnabled: false,
    })
  );

  // Live trading enabled must be rejected by Firestore rules
  await assertFails(
    aliceDb.doc('users/alice/portfolios/live_attempt').set({
      userId: 'alice',
      cash: 25000,
      budget: 5000,
      paperTradingEnabled: true,
      liveTradingEnabled: true,
    })
  );

  // Cross-user and unauthenticated reads must fail
  await assertFails(bobDb.doc('users/alice/portfolios/default').get());
  await assertFails(anonDb.doc('users/alice/portfolios/default').get());
});

test('Order rules enforce approvedWithYes == true and leverage <= 20x', async () => {
  const aliceDb = testEnv.authenticatedContext('alice').firestore();

  // Valid paper order with explicit yes approval and 10x leverage
  await assertSucceeds(
    aliceDb.doc('users/alice/orders/ord_1234567890abcdef').set({
      userId: 'alice',
      orderId: '1234567890abcdef',
      symbol: 'BTC-USDT',
      marketType: 'CRYPTO_FUTURES',
      side: 'LONG',
      qty: 0.25,
      entryPrice: 92500.0,
      stopPrice: 90000.0,
      targetPrice: 98000.0,
      leverage: 10,
      status: 'FILLED',
      approvedWithYes: true,
    })
  );

  // Order without explicit yes approval must be denied
  await assertFails(
    aliceDb.doc('users/alice/orders/ord_unapproved').set({
      userId: 'alice',
      orderId: 'ord_unapproved',
      symbol: 'TSLA',
      marketType: 'US_STOCK',
      side: 'BUY',
      qty: 8,
      entryPrice: 364.18,
      leverage: 1,
      status: 'FILLED',
      approvedWithYes: false,
    })
  );

  // Futures order exceeding 20x max leverage must be denied
  await assertFails(
    aliceDb.doc('users/alice/orders/ord_overleveraged').set({
      userId: 'alice',
      orderId: 'ord_overleveraged',
      symbol: 'BTC-USDT',
      marketType: 'CRYPTO_FUTURES',
      side: 'LONG',
      qty: 1.0,
      entryPrice: 92500.0,
      leverage: 25,
      status: 'FILLED',
      approvedWithYes: true,
    })
  );
});

test('Alert and Watchlist rules enforce owner isolation', async () => {
  const aliceDb = testEnv.authenticatedContext('alice').firestore();
  const bobDb = testEnv.authenticatedContext('bob').firestore();

  await assertSucceeds(
    aliceDb.doc('users/alice/alerts/al_1').set({
      userId: 'alice',
      symbol: 'TSLA',
      kind: 'above',
      threshold: 370.04,
      status: 'armed',
    })
  );

  await assertSucceeds(
    aliceDb.doc('users/alice/watchlists/TSLA').set({
      userId: 'alice',
      symbol: 'TSLA',
      marketType: 'US_STOCK',
    })
  );

  await assertFails(bobDb.doc('users/alice/alerts/al_1').delete());
  await assertFails(bobDb.doc('users/alice/watchlists/TSLA').get());
});
