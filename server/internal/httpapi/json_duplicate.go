package httpapi

import (
	"bytes"
	"encoding/json"
)

// hasDuplicateJSONKeys reports whether raw JSON contains an object with the
// same decoded key more than once. encoding/json silently keeps the last value
// for repeated keys, while the Workers backend rejects ambiguous objects.
func hasDuplicateJSONKeys(raw []byte) bool {
	type frame struct {
		seen    map[string]bool
		wantKey bool
	}
	decoder := json.NewDecoder(bytes.NewReader(raw))
	decoder.UseNumber()
	var stack []*frame
	afterValue := func() {
		if len(stack) > 0 && stack[len(stack)-1].seen != nil {
			stack[len(stack)-1].wantKey = true
		}
	}
	for {
		token, err := decoder.Token()
		if err != nil {
			return false
		}
		if len(stack) > 0 {
			top := stack[len(stack)-1]
			if top.seen != nil && top.wantKey {
				if delim, ok := token.(json.Delim); ok && delim == '}' {
					stack = stack[:len(stack)-1]
					afterValue()
					continue
				}
				key, ok := token.(string)
				if !ok {
					return false
				}
				if top.seen[key] {
					return true
				}
				top.seen[key] = true
				top.wantKey = false
				continue
			}
		}
		if delim, ok := token.(json.Delim); ok {
			switch delim {
			case '{':
				stack = append(stack, &frame{seen: map[string]bool{}, wantKey: true})
				continue
			case '[':
				stack = append(stack, &frame{})
				continue
			case '}', ']':
				if len(stack) > 0 {
					stack = stack[:len(stack)-1]
				}
				afterValue()
				continue
			}
		}
		afterValue()
	}
}
