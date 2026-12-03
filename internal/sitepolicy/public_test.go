package sitepolicy

import "testing"

func TestPolicyFallbackDoesNotRedirectToPolicyEntryPoints(t *testing.T) {
	const api = "https://api.example.com"
	const site = "https://website.example.com"
	for _, tc := range []struct {
		url  string
		want bool
	}{
		{"", false},
		{api + "/policies/privacy?lang=en", false},
		{site + "/privacy/", false},
		{site + "/zh-cn/privacy/", false},
		{site + "/legal/privacy", true},
		{"https://different.example.com/privacy", true},
	} {
		if got := usePolicyFallback(tc.url, "privacy", api, site); got != tc.want {
			t.Errorf("usePolicyFallback(%q) = %v, want %v", tc.url, got, tc.want)
		}
	}
}
