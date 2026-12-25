package store

import (
	"beacon.local/server/internal/domain"
	"errors"
	"path/filepath"
	"testing"
	"time"
)

func TestStateSnapshotsAndExpiryAreConsistent(t *testing.T) {
	s, err := Open(filepath.Join(t.TempDir(), "states.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer s.Close()
	device, err := s.CreateDevice("phone")
	if err != nil {
		t.Fatal(err)
	}
	p := domain.StatePayload{Mode: "state", SchemaVersion: 1, TopicKey: "a", Revision: 1, Body: "first"}
	if _, err = saveRegisteredState(t, s, device.PushKey, p); err != nil {
		t.Fatal(err)
	}
	p.TopicKey = "b"
	if _, err = saveRegisteredState(t, s, device.PushKey, p); err != nil {
		t.Fatal(err)
	}
	first, err := s.StatePage(device.DeviceID, "", "", "", 1)
	if err != nil {
		t.Fatal(err)
	}
	token := first["snapshot_token"].(string)
	page := first["page_cursor"].(string)
	p.Revision = 2
	p.Body = "newer"
	if _, err = saveRegisteredState(t, s, device.PushKey, p); err != nil {
		t.Fatal(err)
	}
	second, err := s.StatePage(device.DeviceID, "", token, page, 1)
	if err != nil {
		t.Fatal(err)
	}
	if second["states"].([]domain.StateRecord)[0].Revision != 1 {
		t.Fatal("snapshot changed between pages")
	}
	delta, err := s.StatePage(device.DeviceID, second["next_cursor"].(string), "", "", 100)
	if err != nil {
		t.Fatal(err)
	}
	if records := delta["states"].([]domain.StateRecord); len(records) != 1 || records[0].Revision != 2 {
		t.Fatal("lost concurrent change", records)
	}
	other, _ := s.CreateDevice("other")
	if _, err = s.StatePage(other.DeviceID, delta["next_cursor"].(string), "", "", 100); !errors.Is(err, ErrStateCursorExpired) {
		t.Fatal("cross-device cursor accepted", err)
	}
	if _, err = s.db.Exec("UPDATE current_states SET expires=? WHERE device=? AND topic='b'", time.Now().UnixMilli()-1, device.DeviceID); err != nil {
		t.Fatal(err)
	}
	expired, err := s.StatePage(device.DeviceID, delta["next_cursor"].(string), "", "", 100)
	if err != nil {
		t.Fatal(err)
	}
	records := expired["states"].([]domain.StateRecord)
	if len(records) != 1 || !records[0].Deleted {
		t.Fatal("expiry not synchronized", records)
	}
	if _, err = saveRegisteredState(t, s, device.PushKey, p); err != nil {
		t.Fatal("retry of expired revision should remain idempotent", err)
	}
	current, err := s.StatePage(device.DeviceID, "", "", "", 100)
	if err != nil || len(current["states"].([]domain.StateRecord)) != 1 {
		t.Fatal("retry resurrected expired state", err)
	}
}

func TestApplicationDeletionInvalidatesStaleSyncSnapshots(t *testing.T) {
	s, err := Open(filepath.Join(t.TempDir(), "app-snapshots.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer s.Close()
	device, _ := s.CreateDevice("phone")
	other, _ := s.CreateDevice("other")
	app, _ := s.CreateApplication(device.DeviceID, "app", 5)
	appState := domain.StatePayload{Mode: "state", SchemaVersion: 1, TopicKey: "app-topic", Revision: 1, Body: "secret"}
	if _, err = saveRegisteredState(t, s, app.Token, appState); err != nil {
		t.Fatal(err)
	}
	defaultState := domain.StatePayload{Mode: "state", SchemaVersion: 1, TopicKey: "default-topic", Revision: 1, Body: "default"}
	if _, err = saveRegisteredState(t, s, device.PushKey, defaultState); err != nil {
		t.Fatal(err)
	}
	if _, err = saveRegisteredState(t, s, other.PushKey, defaultState); err != nil {
		t.Fatal(err)
	}
	states, err := s.StatePage(device.DeviceID, "", "", "", 1)
	if err != nil {
		t.Fatal(err)
	}
	stateToken := states["snapshot_token"].(string)
	topics, err := s.TopicPage(device.DeviceID, "", "", "", 1)
	if err != nil {
		t.Fatal(err)
	}
	topicToken := topics["snapshot_token"].(string)
	otherStates, err := s.StatePage(other.DeviceID, "", "", "", 1)
	if err != nil {
		t.Fatal(err)
	}
	statePage, err := s.StatePage(device.DeviceID, "", stateToken, "1", 1)
	if err != nil {
		t.Fatal(err)
	}
	if records := statePage["states"].([]domain.StateRecord); len(records) != 1 || records[0].ApplicationID != app.ID || records[0].Body != "secret" {
		t.Fatalf("unexpected second page before delete: %+v", records)
	}
	topicPage, err := s.TopicPage(device.DeviceID, "", topicToken, "1", 1)
	if err != nil {
		t.Fatal(err)
	}
	if records := topicPage["topics"].([]domain.TopicRecord); len(records) != 1 || records[0].Application != app.ID || records[0].Topic != appState.TopicKey {
		t.Fatalf("unexpected topic page before delete: %+v", records)
	}
	if err = s.RevokeApplication(app.ID); err != nil {
		t.Fatal(err)
	}
	if _, err = s.DeleteApplication(app.ID); err != nil {
		t.Fatal(err)
	}
	if _, err = s.StatePage(device.DeviceID, "", stateToken, "1", 1); !errors.Is(err, ErrStateCursorExpired) {
		t.Fatalf("stale state snapshot survived application delete: %v", err)
	}
	if _, err = s.TopicPage(device.DeviceID, "", topicToken, "1", 1); !errors.Is(err, ErrStateCursorExpired) {
		t.Fatalf("stale topic snapshot survived application delete: %v", err)
	}
	fresh, err := s.StatePage(device.DeviceID, "", "", "", 100)
	if err != nil {
		t.Fatal(err)
	}
	if records := fresh["states"].([]domain.StateRecord); len(records) != 1 || records[0].ApplicationID != "" || records[0].Body != "default" {
		t.Fatalf("unexpected fresh state snapshot: %+v", records)
	}
	freshTopics, err := s.TopicPage(device.DeviceID, "", "", "", 100)
	if err != nil {
		t.Fatal(err)
	}
	if records := freshTopics["topics"].([]domain.TopicRecord); len(records) != 1 || records[0].Application != "" || records[0].Topic != defaultState.TopicKey {
		t.Fatalf("unexpected fresh topic snapshot: %+v", records)
	}
	kept, err := s.StatePage(other.DeviceID, "", otherStates["snapshot_token"].(string), "", 100)
	if err != nil || len(kept["states"].([]domain.StateRecord)) != 1 {
		t.Fatalf("other device snapshot removed: %v %+v", err, kept)
	}
}

func TestApplicationDeletionRemovesOnlyItsOwnStates(t *testing.T) {
	s, err := Open(filepath.Join(t.TempDir(), "app-states.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer s.Close()
	device, _ := s.CreateDevice("phone")
	app, _ := s.CreateApplication(device.DeviceID, "app", 5)
	p := domain.StatePayload{Mode: "state", SchemaVersion: 1, TopicKey: "same", Revision: 1, Body: "current"}
	if _, err = saveRegisteredState(t, s, app.Token, p); err != nil {
		t.Fatal(err)
	}
	if _, err = saveRegisteredState(t, s, device.PushKey, p); err != nil {
		t.Fatal(err)
	}
	initial, err := s.StatePage(device.DeviceID, "", "", "", 100)
	if err != nil {
		t.Fatal(err)
	}
	if err = s.RevokeApplication(app.ID); err != nil {
		t.Fatal(err)
	}
	if _, err = s.DeleteApplication(app.ID); err != nil {
		t.Fatal(err)
	}
	page, err := s.StatePage(device.DeviceID, initial["next_cursor"].(string), "", "", 100)
	if err != nil {
		t.Fatal(err)
	}
	if records := page["states"].([]domain.StateRecord); len(records) != 1 || !records[0].Deleted || records[0].ApplicationID != app.ID {
		t.Fatal("wrong deletion", records)
	}
	latest, err := s.StatePage(device.DeviceID, "", "", "", 100)
	if err != nil || len(latest["states"].([]domain.StateRecord)) != 1 {
		t.Fatal("other namespace removed", err)
	}
}
