package billing_test

import (
	"testing"

	"github.com/google/uuid"
)

func TestManagedRefundWebhookSettlesOnce(t *testing.T) {
	e := newEnv(t, true)
	wid := e.signup("refund-lifecycle").newWorkspace("Refund lifecycle")
	request, order := uuid.New(), "in_"+uuid.NewString()
	if _, err := e.d.DB.Pool.Exec(t.Context(), `INSERT INTO billing_stripe_orders
		(id, workspace_id, kind, status, amount_minor, currency, created_at, paid_at)
		VALUES ($1,$2,'subscription','paid',1000,'USD',now(),now())`, order, wid); err != nil {
		t.Fatal(err)
	}
	if _, err := e.d.DB.Pool.Exec(t.Context(), `INSERT INTO billing_stripe_refunds
		(request_id, order_id, charge_id, amount_minor, prior_refunded_minor, status)
		VALUES ($1,$2,'ch_fixture',300,200,'requested')`, request, order); err != nil {
		t.Fatal(err)
	}
	refund := map[string]any{"id": "re_fixture", "object": "refund", "charge": "ch_fixture", "amount": 300, "status": "pending",
		"metadata": map[string]string{"opendesk_refund_request": request.String()}}
	expect(t, e.event("evt_refund_created", "refund.created", refund), 200, "")
	if status := e.scalar(`SELECT status FROM billing_stripe_refunds WHERE request_id = $1`, request); status != "pending" {
		t.Fatalf("requested refund = %v", status)
	}
	refund["status"] = "succeeded"
	expect(t, e.event("evt_refund_succeeded", "refund.updated", refund), 200, "")
	expect(t, e.event("evt_refund_succeeded_again", "refund.updated", refund), 200, "")
	refund["status"] = "pending"
	expect(t, e.event("evt_refund_stale_pending", "refund.updated", refund), 200, "")
	if status := e.scalar(`SELECT status FROM billing_stripe_refunds WHERE request_id = $1`, request); status != "succeeded" {
		t.Fatalf("confirmed refund = %v", status)
	}
	if refunded := e.scalar(`SELECT refunded_minor FROM billing_stripe_orders WHERE id = $1`, order); refunded != int64(500) {
		t.Fatalf("refunded total = %v", refunded)
	}
}
