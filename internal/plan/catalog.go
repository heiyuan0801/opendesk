package plan

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"maps"
	"math"
	"strings"
	"unicode"
	"unicode/utf8"

	"github.com/useopendesk/opendesk/internal/displayname"
)

// Offer exposes the configured base limits. AI usage and total storage are per
// workspace on Free, per subscription seat on the paid plans.
type Offer struct {
	Name                  string  `json:"name,omitempty"`
	Description           string  `json:"description,omitempty"`
	MaxMailboxes          int     `json:"max_mailboxes"`
	MaxMembers            int     `json:"max_members"`
	MonthlyAIUSD          float64 `json:"monthly_ai_usd"`
	ImportFilesPerMessage int     `json:"import_files_per_message"`
	ImportMessageBytes    int64   `json:"import_message_bytes"`
	ImportBytes           int64   `json:"import_bytes"`
	CollabStorageBytes    int64   `json:"collab_storage_bytes"`
}

// CatalogOverride contains values that an operator explicitly overrides.
type CatalogOverride struct {
	Name                  *string  `json:"name,omitempty"`
	Description           *string  `json:"description,omitempty"`
	MaxMailboxes          *int     `json:"max_mailboxes,omitempty"`
	MaxMembers            *int     `json:"max_members,omitempty"`
	MonthlyAIUSD          *float64 `json:"monthly_ai_usd,omitempty"`
	ImportFilesPerMessage *int     `json:"import_files_per_message,omitempty"`
	ImportMessageBytes    *int64   `json:"import_message_bytes,omitempty"`
	ImportBytes           *int64   `json:"import_bytes,omitempty"`
	CollabStorageBytes    *int64   `json:"collab_storage_bytes,omitempty"`
}

// ConfigureCatalog loads instance-wide overrides of the three built-in plans at startup.
// An empty value uses the built-in definitions. A malformed catalog fails startup.
func (s *Service) ConfigureCatalog(raw string) error {
	if strings.TrimSpace(raw) == "" {
		s.catalog = nil
		return nil
	}
	var overrides map[string]CatalogOverride
	d := json.NewDecoder(strings.NewReader(raw))
	d.DisallowUnknownFields()
	if err := d.Decode(&overrides); err != nil || overrides == nil {
		return errors.New("BILLING_PLAN_CATALOG must be an object of plan overrides with supported fields")
	}
	if err := d.Decode(new(any)); err != io.EOF {
		return errors.New("BILLING_PLAN_CATALOG must contain one JSON object")
	}
	catalog := make(map[string]Offer, len(overrides))
	for id, override := range overrides {
		if id != Free && !PaidPlan(id) {
			return errors.New("BILLING_PLAN_CATALOG supports free, pro and premium plan IDs")
		}
		offer, err := override.apply(id, defaultOffer(id))
		if err != nil {
			return fmt.Errorf("BILLING_PLAN_CATALOG %s: %w", id, err)
		}
		catalog[id] = offer
	}
	s.catalog = catalog
	return nil
}

// Offers returns only the plans customized by this instance. Clients use their
// translated names and standard offer copy for omitted entries.
func (s *Service) Offers() map[string]Offer { return maps.Clone(s.catalog) }

func (s *Service) offer(id string) Offer {
	if offer, ok := s.catalog[id]; ok {
		return offer
	}
	return defaultOffer(id)
}

// DefaultOffers supplies the built-in plans for settings forms.
func DefaultOffers() map[string]Offer {
	return map[string]Offer{Free: defaultOffer(Free), Pro: defaultOffer(Pro), Premium: defaultOffer(Premium)}
}

func defaultOffer(id string) Offer {
	switch id {
	case Premium:
		return Offer{MonthlyAIUSD: PremiumUSDPerSeat.USD(), ImportFilesPerMessage: PaidImportFilesPerMessage,
			ImportMessageBytes: PaidImportMessageBytes, ImportBytes: PremiumImportBytesPerSeat, CollabStorageBytes: PremiumCollabStorageBytesPerSeat}
	case Pro:
		return Offer{MonthlyAIUSD: ProUSDPerSeat.USD(), ImportFilesPerMessage: PaidImportFilesPerMessage,
			ImportMessageBytes: PaidImportMessageBytes, ImportBytes: ProImportBytesPerSeat, CollabStorageBytes: ProCollabStorageBytesPerSeat}
	default:
		return Offer{MaxMailboxes: FreeMaxMailboxes, MaxMembers: FreeMaxMembers, MonthlyAIUSD: FreeMonthlyUSD.USD(),
			ImportFilesPerMessage: FreeImportFilesPerMessage, ImportMessageBytes: FreeImportMessageBytes, ImportBytes: FreeImportBytes}
	}
}

func (o CatalogOverride) apply(id string, offer Offer) (Offer, error) {
	if o.Name != nil {
		name, err := displayname.Validate("Plan name", *o.Name, displayname.Workspace, false)
		if err != nil {
			return Offer{}, err
		}
		offer.Name = name
	}
	if o.Description != nil {
		description := strings.TrimSpace(*o.Description)
		if utf8.RuneCountInString(description) > 280 || strings.IndexFunc(description, unicode.IsControl) >= 0 {
			return Offer{}, errors.New("description must be a single line of up to 280 characters")
		}
		offer.Description = description
	}
	for _, field := range []struct {
		key string
		src *int
		dst *int
	}{
		{"max_mailboxes", o.MaxMailboxes, &offer.MaxMailboxes},
		{"max_members", o.MaxMembers, &offer.MaxMembers},
		{"import_files_per_message", o.ImportFilesPerMessage, &offer.ImportFilesPerMessage},
	} {
		if field.src != nil {
			if *field.src < 0 || *field.src > math.MaxInt32 {
				return Offer{}, fmt.Errorf("%s must be between 0 and %d", field.key, math.MaxInt32)
			}
			*field.dst = *field.src
		}
	}
	for _, field := range []struct {
		key string
		src *int64
		dst *int64
	}{
		{"import_message_bytes", o.ImportMessageBytes, &offer.ImportMessageBytes},
		{"import_bytes", o.ImportBytes, &offer.ImportBytes},
		{"collab_storage_bytes", o.CollabStorageBytes, &offer.CollabStorageBytes},
	} {
		if field.src != nil {
			if *field.src < 0 || *field.src > (1<<53)-1 {
				return Offer{}, fmt.Errorf("%s must be a nonnegative integer safe to represent in JSON", field.key)
			}
			*field.dst = *field.src
		}
	}
	if o.CollabStorageBytes != nil && id == Free {
		return Offer{}, errors.New("collab_storage_bytes is available on paid plans")
	}
	if o.MonthlyAIUSD != nil {
		amount := *o.MonthlyAIUSD
		if amount < 0 || amount > 1_000_000 || FromUSD(amount).USD() != amount {
			return Offer{}, errors.New("monthly_ai_usd must be between 0 and 1000000, with at most six decimal places")
		}
		offer.MonthlyAIUSD = amount
	}
	return offer, nil
}
