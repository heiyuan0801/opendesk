// Package sitepolicy stores the instance's public business policies and their drafts.
package sitepolicy

import (
	"context"
	"slices"
	"strings"
	"time"
	"unicode"
	"unicode/utf8"

	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/httpx"
)

type Language struct {
	Code         string `json:"code"`
	Name         string `json:"name"`
	contactTitle string
}

var languages = []Language{
	{"en", "English", "Contact and support"},
	{"zh-CN", "简体中文", "联系与支持"},
	{"zh-TW", "繁體中文", "聯絡與支援"},
	{"es", "Español", "Contacto y soporte"},
	{"fr", "Français", "Contact et assistance"},
	{"de", "Deutsch", "Kontakt und Support"},
	{"pt", "Português", "Contacto e suporte"},
	{"it", "Italiano", "Contatti e assistenza"},
	{"nl", "Nederlands", "Contact en ondersteuning"},
	{"pl", "Polski", "Kontakt i pomoc"},
	{"cs", "Čeština", "Kontakt a podpora"},
	{"ja", "日本語", "お問い合わせとサポート"},
	{"ko", "한국어", "문의 및 지원"},
	{"tr", "Türkçe", "İletişim ve destek"},
	{"az", "Azərbaycan dili", "Əlaqə və dəstək"},
	{"ar", "العربية", "التواصل والدعم"},
	{"vi", "Tiếng Việt", "Liên hệ và hỗ trợ"},
	{"id", "Bahasa Indonesia", "Kontak dan dukungan"},
	{"th", "ไทย", "ติดต่อและขอความช่วยเหลือ"},
}

func Languages() []Language { return slices.Clone(languages) }

func LanguageName(code string) string {
	for _, lang := range languages {
		if lang.Code == code {
			return lang.Name
		}
	}
	return ""
}

func contactTitle(code string) string {
	for _, lang := range languages {
		if lang.Code == code {
			return lang.contactTitle
		}
	}
	return languages[0].contactTitle
}

// MatchLanguage maps a regional preference to the corresponding policy language.
func MatchLanguage(tag string) string {
	tag = strings.ToLower(strings.ReplaceAll(strings.TrimSpace(tag), "_", "-"))
	if tag == "zh" || strings.HasPrefix(tag, "zh-") {
		for _, part := range strings.Split(tag, "-")[1:] {
			if part == "hant" || part == "tw" || part == "hk" || part == "mo" {
				return "zh-TW"
			}
		}
		return "zh-CN"
	}
	base, _, _ := strings.Cut(tag, "-")
	if LanguageName(base) != "" {
		return base
	}
	return ""
}

func ValidKind(kind string) bool {
	switch kind {
	case "privacy", "terms", "refund", "contact":
		return true
	default:
		return false
	}
}

type Content struct {
	Title string `json:"title" maxLength:"200"`
	Body  string `json:"body" maxLength:"16000"`
}

func (c Content) Normalize() (Content, error) {
	c.Title = strings.TrimSpace(c.Title)
	c.Body = strings.TrimSpace(strings.ReplaceAll(strings.ReplaceAll(c.Body, "\r\n", "\n"), "\r", "\n"))
	if !utf8.ValidString(c.Title) || c.Title == "" || utf8.RuneCountInString(c.Title) > 200 ||
		strings.IndexFunc(c.Title, unicode.IsControl) >= 0 {
		return c, httpx.Validation("Enter a single-line policy title with up to 200 characters.")
	}
	if !utf8.ValidString(c.Body) || c.Body == "" || utf8.RuneCountInString(c.Body) > 16000 ||
		strings.IndexFunc(c.Body, func(r rune) bool { return unicode.IsControl(r) && r != '\n' && r != '\t' }) >= 0 {
		return c, httpx.Validation("Enter policy text with up to 16,000 characters.")
	}
	return c, nil
}

type Document struct {
	Kind           string     `json:"kind"`
	Language       string     `json:"language"`
	DraftTitle     string     `json:"draft_title"`
	DraftBody      string     `json:"draft_body"`
	PublishedTitle string     `json:"published_title"`
	PublishedBody  string     `json:"published_body"`
	PublishedAt    *time.Time `json:"published_at"`
}

const columns = `kind, language, draft_title, draft_body, published_title, published_body, published_at`

func readDocument(row pgx.Row) (Document, error) {
	var d Document
	err := row.Scan(&d.Kind, &d.Language, &d.DraftTitle, &d.DraftBody, &d.PublishedTitle, &d.PublishedBody, &d.PublishedAt)
	return d, err
}

func List(ctx context.Context, q db.Querier) ([]Document, error) {
	rows, err := q.Query(ctx, `SELECT `+columns+` FROM site_policy_documents ORDER BY kind, language`)
	if err != nil {
		return nil, err
	}
	documents, err := pgx.CollectRows(rows, func(row pgx.CollectableRow) (Document, error) { return readDocument(row) })
	if err == nil && documents == nil {
		documents = []Document{}
	}
	return documents, err
}

// Save changes only the draft until an operator explicitly publishes it.
func Save(ctx context.Context, q db.Querier, kind, lang string, c Content, publish bool) (Document, error) {
	row := q.QueryRow(ctx, `
		INSERT INTO site_policy_documents (kind, language, draft_title, draft_body, published_title, published_body, published_at)
		VALUES ($1, $2, $3, $4, CASE WHEN $5 THEN $3 ELSE '' END, CASE WHEN $5 THEN $4 ELSE '' END, CASE WHEN $5 THEN now() END)
		ON CONFLICT (kind, language) DO UPDATE SET
			draft_title = EXCLUDED.draft_title, draft_body = EXCLUDED.draft_body,
			published_title = CASE WHEN $5 THEN EXCLUDED.published_title ELSE site_policy_documents.published_title END,
			published_body = CASE WHEN $5 THEN EXCLUDED.published_body ELSE site_policy_documents.published_body END,
			published_at = CASE WHEN $5 THEN EXCLUDED.published_at ELSE site_policy_documents.published_at END
		RETURNING `+columns, kind, lang, c.Title, c.Body, publish)
	return readDocument(row)
}

func Unpublish(ctx context.Context, q db.Querier, kind, lang string) (Document, error) {
	return readDocument(q.QueryRow(ctx, `
		UPDATE site_policy_documents SET published_title = '', published_body = '', published_at = NULL
		WHERE kind = $1 AND language = $2 RETURNING `+columns, kind, lang))
}

type publishedDocument struct {
	Kind     string
	Language string
	Title    string
	Body     string
}

func published(ctx context.Context, q db.Querier, lang, kind string) ([]publishedDocument, error) {
	rows, err := q.Query(ctx, `
		SELECT DISTINCT ON (kind) kind, language, published_title, published_body
		FROM site_policy_documents WHERE published_at IS NOT NULL AND ($2 = '' OR kind = $2)
		ORDER BY kind, (language = $1) DESC, (language = 'en') DESC, language`, lang, kind)
	if err != nil {
		return nil, err
	}
	return pgx.CollectRows(rows, func(row pgx.CollectableRow) (publishedDocument, error) {
		var d publishedDocument
		err := row.Scan(&d.Kind, &d.Language, &d.Title, &d.Body)
		return d, err
	})
}
