package growth

import (
	"context"
	"os"
	"testing"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/db"
)

func TestFirstPaidReferral(t *testing.T) {
	dsn := os.Getenv("OPENDESK_TEST_DATABASE_URL")
	if dsn == "" {
		t.Skip("set OPENDESK_TEST_DATABASE_URL to run the growth integration test")
	}
	ctx := context.Background()
	if err := db.Migrate(ctx, dsn); err != nil {
		t.Fatal(err)
	}
	pool, err := db.Open(ctx, dsn, dsn)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(pool.Close)
	tx, err := pool.Pool.Begin(ctx)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = tx.Rollback(ctx) })
	exec := func(query string, args ...any) {
		t.Helper()
		if _, err := tx.Exec(ctx, query, args...); err != nil {
			t.Fatal(err)
		}
	}
	account := func() uuid.UUID {
		id := uuid.New()
		exec(`INSERT INTO users (id, email) VALUES ($1, $2)`, id, id.String()+"@example.test")
		return id
	}
	workspace := func(owner uuid.UUID) uuid.UUID {
		id := uuid.New()
		exec(`INSERT INTO workspaces (id, name, slug, widget_key) VALUES ($1, 'Growth test', $2, $2)`, id, id.String())
		exec(`INSERT INTO members (workspace_id, user_id, role) VALUES ($1, $2, 'owner')`, id, owner)
		return id
	}
	signup := func(owner uuid.UUID, link uuid.UUID) uuid.UUID {
		if err := RecordSignup(ctx, tx, owner, link.String()); err != nil {
			t.Fatal(err)
		}
		buyer := workspace(owner)
		if err := AssignWorkspace(ctx, tx, owner, buyer); err != nil {
			t.Fatal(err)
		}
		return buyer
	}
	record := func(p Purchase) {
		t.Helper()
		if err := RecordPurchase(ctx, tx, p); err != nil {
			t.Fatal(err)
		}
	}

	referrer := workspace(account())
	campaign, linkID, directID := uuid.New(), uuid.New(), uuid.New()
	exec(`INSERT INTO growth_campaigns (id, name, reward_bps, stripe_promotion_code, enabled)
		VALUES ($1, 'Launch campaign', 1250, 'promo_test', true)`, campaign)
	exec(`INSERT INTO growth_referral_links (id, campaign_id, referrer_workspace_id) VALUES ($1, $2, $3), ($4, $2, NULL)`, linkID, campaign, referrer, directID)

	owner := account()
	buyer := signup(owner, linkID)
	secondSpace := workspace(owner)
	if err := AssignWorkspace(ctx, tx, owner, secondSpace); err != nil {
		t.Fatal(err)
	}
	if promo, err := StripePromotion(ctx, tx, buyer); promo != "promo_test" || err != nil {
		t.Fatalf("before payment, promotion = %q, %v", promo, err)
	}
	exec(`UPDATE growth_campaigns SET reward_bps = 9000 WHERE id = $1`, campaign)
	p := Purchase{WorkspaceID: buyer, Provider: "stripe", PaymentID: uuid.NewString(), AmountMinor: 1_999, Currency: "usd"}
	record(p)
	record(p)
	record(Purchase{WorkspaceID: buyer, Provider: "stripe", PaymentID: uuid.NewString(), AmountMinor: 3_000, Currency: "USD"})
	record(Purchase{WorkspaceID: secondSpace, Provider: "stripe", PaymentID: uuid.NewString(), AmountMinor: 3_000, Currency: "USD"})
	assertReward(t, ctx, tx, buyer, referrer, 249, false)
	var unattributed int
	if err := tx.QueryRow(ctx, `SELECT count(*) FROM growth_rewards WHERE buyer_workspace_id IN ($1, $2)`, buyer, secondSpace).Scan(&unattributed); err != nil || unattributed != 1 {
		t.Fatalf("expected a single conversion for both workspaces, got %d, %v", unattributed, err)
	}
	if promo, err := StripePromotion(ctx, tx, buyer); promo != "" || err != nil {
		t.Fatalf("after payment, promotion = %q, %v", promo, err)
	}
	if err := ReversePurchase(ctx, tx, p.Provider, p.PaymentID); err != nil {
		t.Fatal(err)
	}
	assertReward(t, ctx, tx, buyer, referrer, 249, true)

	lateBuyer := signup(account(), linkID)
	late := Purchase{WorkspaceID: lateBuyer, Provider: "wechat", PaymentID: uuid.NewString(), AmountMinor: 2_000, Currency: "CNY"}
	if err := ReversePurchase(ctx, tx, late.Provider, late.PaymentID); err != nil {
		t.Fatal(err)
	}
	record(late)
	assertReward(t, ctx, tx, lateBuyer, referrer, 1800, true)

	directBuyer := signup(account(), directID)
	record(Purchase{WorkspaceID: directBuyer, Provider: "alipay", PaymentID: uuid.NewString(), AmountMinor: 2_000, Currency: "CNY"})
	assertReward(t, ctx, tx, directBuyer, uuid.Nil, 0, false)
}

func assertReward(t *testing.T, ctx context.Context, tx pgx.Tx, buyer, referrer uuid.UUID, amount int64, reversed bool) {
	t.Helper()
	var reward int64
	var assigned *uuid.UUID
	var wasReversed bool
	err := tx.QueryRow(ctx, `SELECT reward_minor, referrer_workspace_id, reversed_at IS NOT NULL FROM growth_rewards
		WHERE buyer_workspace_id = $1`, buyer).Scan(&reward, &assigned, &wasReversed)
	if err != nil {
		t.Fatal(err)
	}
	if reward != amount || (assigned == nil && referrer != uuid.Nil) || (assigned != nil && *assigned != referrer) || wasReversed != reversed {
		t.Fatalf("reward = %d, referrer = %v, reversed = %v", reward, assigned, wasReversed)
	}
}
