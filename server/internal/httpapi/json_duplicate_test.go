package httpapi

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
)

func rawAPIRequest(a *api, method, path, token, body string) *httptest.ResponseRecorder {
	r := httptest.NewRequest(method, path, bytes.NewBufferString(body))
	r.Header.Set("Content-Type", "application/json")
	if token != "" {
		r.Header.Set("Authorization", "Bearer "+token)
	}
	w := httptest.NewRecorder()
	a.handler().ServeHTTP(w, r)
	return w
}

func TestJSONDuplicateKeyDetection(t *testing.T) {
	for _, test := range []struct {
		raw       string
		duplicate bool
	}{
		{`{"body":"hello"}`, false},
		{`{"body":"first","body":"second"}`, true},
		{`{"body":"first","\u0062ody":"second"}`, true},
		{`{"a":{"x":1,"y":2},"b":{"x":3}}`, false},
		{`{"a":{"x":1,"x":2}}`, true},
		{`{"blocks":[{"id":"a","text":"one"},{"id":"b","text":"two"}]}`, false},
		{`{"blocks":[{"id":"a","id":"b"}]}`, true},
		{`{"list":[1,2,3],"nested":[[{"k":1}]]}`, false},
		{`{"list":[{"k":1,"k":2}]}`, true},
		{`[{"a":1},{"a":2}]`, false},
		{`[{"a":1,"a":2}]`, true},
	} {
		if hasDuplicateJSONKeys([]byte(test.raw)) != test.duplicate {
			t.Errorf("unexpected duplicate-key result for %s", test.raw)
		}
	}
}

func TestAPIsRejectDuplicateJSONKeys(t *testing.T) {
	a, one, _, _ := setupAPI(t)
	code, err := a.service.CreateBindingCode("phone", time.Minute)
	if err != nil {
		t.Fatal(err)
	}
	for _, test := range []struct {
		name   string
		path   string
		token  string
		body   string
		status int
		code   string
	}{
		{"push duplicate body", "/api/v1/push", one.PushKey, `{"body":"first","body":"second"}`, http.StatusBadRequest, "invalid_message"},
		{"push escaped duplicate body", "/api/v1/push", one.PushKey, `{"body":"first","\u0062ody":"second"}`, http.StatusBadRequest, "invalid_message"},
		{"push duplicate nested action key", "/api/v1/push", one.PushKey, `{"body":"ok","actions":[{"title":"a","url":"https://example.com","title":"b"}]}`, http.StatusBadRequest, "invalid_message"},
		{"ack duplicate ids", "/api/v1/messages/ack", one.ReceiveToken, `{"ids":["a"],"ids":["b"]}`, http.StatusBadRequest, "invalid_ack"},
		{"bind duplicate code", "/api/v1/bind", "", `{"binding_code":"` + code.Code + `","binding_code":"` + code.Code + `","device_name":"phone"}`, http.StatusBadRequest, "invalid_binding_request"},
	} {
		t.Run(test.name, func(t *testing.T) {
			w := rawAPIRequest(a, http.MethodPost, test.path, test.token, test.body)
			if w.Code != test.status {
				t.Fatalf("status = %d, want %d: %s", w.Code, test.status, w.Body.String())
			}
			var response struct {
				Error string `json:"error"`
			}
			if err := json.Unmarshal(w.Body.Bytes(), &response); err != nil || response.Error != test.code {
				t.Fatalf("error = %q, want %q: %s", response.Error, test.code, w.Body.String())
			}
		})
	}
	var stored int
	if err := a.db.QueryRow("SELECT COUNT(*) FROM messages").Scan(&stored); err != nil || stored != 0 {
		t.Fatalf("duplicate-key requests stored %d messages (err %v)", stored, err)
	}
}
