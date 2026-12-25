package main

import (
	"context"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"os"
	"os/signal"
	"strings"
	"syscall"
	"time"

	"github.com/armanlife/arman-vpn-client/core/internal/accounts"
	"github.com/armanlife/arman-vpn-client/core/internal/config"
	"github.com/armanlife/arman-vpn-client/core/internal/fxa"
	"github.com/armanlife/arman-vpn-client/core/internal/logx"
	"github.com/armanlife/arman-vpn-client/core/internal/service"
)

const (
	defaultVegaEmail        = "firefox-account@vega-local"
	fxaErrnoUnverifiedAcct  = 104
	fxaErrnoUnverifiedSess  = 138
)

type fxaExchangeResult struct {
	Status       string `json:"status"`
	Email        string `json:"email"`
	AccessToken  string `json:"access_token"`
	RefreshToken string `json:"refresh_token"`
	Scope        string `json:"scope"`
	ExpiresIn    int    `json:"expires_in"`
}

func saveTokensToStore(dataDir, email string, creds *fxa.SavedTokens) error {
	store, err := accounts.OpenStore(dataDir)
	if err != nil {
		return fmt.Errorf("open accounts store: %w", err)
	}
	targetEmail := strings.TrimSpace(email)
	if targetEmail == "" {
		targetEmail = defaultVegaEmail
	}
	existing, _ := store.List()
	for _, acc := range existing {
		if strings.EqualFold(acc.Email, targetEmail) || acc.Email == defaultVegaEmail {
			return store.SaveCredentials(acc.ID, creds)
		}
	}
	_, _, err = store.Add(targetEmail, creds, time.Now().UTC())
	return err
}

func runFxaExchange(dataDir string) error {
	sessionToken := strings.TrimSpace(os.Getenv("FXA_SESSION_TOKEN"))
	if len(sessionToken) != 64 {
		return errors.New("FXA_SESSION_TOKEN must be a 64-character hex string")
	}
	email := strings.TrimSpace(os.Getenv("FXA_EMAIL"))
	if email == "" {
		email = defaultVegaEmail
	}

	ctx, cancel := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer cancel()
	ctx, timeoutCancel := context.WithTimeout(ctx, 10*time.Minute)
	defer timeoutCancel()

	// Poll Mozilla FxA until email/TOTP confirmation completes inside the WebView.
	for {
		verified, err := fxa.SessionVerified(ctx, sessionToken)
		if err == nil && verified {
			break
		}
		if fxa.Errno(err) != 0 {
			return fmt.Errorf("firefox verification failed: %s", fxa.Message(err))
		}
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-time.After(3 * time.Second):
		}
	}

	// Exchange verified session token for offline OAuth tokens (retry transient 104/138).
	var token *fxa.TokenResponse
	var err error
	for attempt := 0; ; attempt++ {
		token, err = fxa.OAuthToken(ctx, sessionToken)
		errno := fxa.Errno(err)
		if err == nil || attempt >= 9 ||
			(errno != fxaErrnoUnverifiedAcct && errno != fxaErrnoUnverifiedSess) {
			break
		}
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-time.After(3 * time.Second):
		}
	}
	if err != nil {
		return fmt.Errorf("firefox token exchange failed: %s", fxa.Message(err))
	}

	// End temporary browser session token so Mozilla Connected Services stays clean.
	_ = fxa.DestroySession(ctx, sessionToken)

	saved := &fxa.SavedTokens{
		AccessToken:  token.AccessToken,
		RefreshToken: token.RefreshToken,
		Scope:        token.Scope,
		ExpiresIn:    token.ExpiresIn,
		ObtainedAt:   time.Now().UTC(),
	}
	if err := saveTokensToStore(dataDir, email, saved); err != nil {
		return err
	}

	out, err := json.Marshal(fxaExchangeResult{
		Status:       "ok",
		Email:        email,
		AccessToken:  token.AccessToken,
		RefreshToken: token.RefreshToken,
		Scope:        token.Scope,
		ExpiresIn:    token.ExpiresIn,
	})
	if err != nil {
		return err
	}
	fmt.Println(string(out))
	return nil
}

func main() {
	dataDir := flag.String("data-dir", "", "Data directory for Arman VPN core")
	socksAddr := flag.String("socks", config.DefaultProxyListen, "Loopback SOCKS5 listen address")
	fxaExchange := flag.Bool("fxa-exchange", false, "Exchange FXA_SESSION_TOKEN for Firefox Account OAuth tokens and exit")
	flag.Parse()

	if strings.TrimSpace(*dataDir) == "" {
		fmt.Fprintln(os.Stderr, "error: --data-dir is required")
		os.Exit(2)
	}

	paths, err := service.ResolveDataPaths(*dataDir)
	if err != nil {
		fmt.Fprintf(os.Stderr, "error: resolve data paths: %v\n", err)
		os.Exit(1)
	}

	if *fxaExchange {
		if err := runFxaExchange(paths.Dir); err != nil {
			fmt.Fprintf(os.Stderr, "error: %v\n", err)
			os.Exit(1)
		}
		return
	}

	cfg, err := service.LoadConfig(paths, false)
	if err != nil {
		fmt.Fprintf(os.Stderr, "error: load config: %v\n", err)
		os.Exit(1)
	}

	cfg.Proxy.Listen = strings.TrimSpace(*socksAddr)
	cfg.Proxy.IdleSleep = 0
	cfg.Dashboard.Enabled = false
	if err := cfg.Validate(); err != nil {
		fmt.Fprintf(os.Stderr, "error: invalid config: %v\n", err)
		os.Exit(1)
	}
	if err := config.Save(paths.Config, cfg); err != nil {
		fmt.Fprintf(os.Stderr, "error: save config: %v\n", err)
		os.Exit(1)
	}

	// Real Firefox Account OAuth credentials supplied by VEGA's encrypted Vault.
	// Never fabricated: if absent or rejected upstream, the real daemon reports an authentic error.
	if token := strings.TrimSpace(os.Getenv("ARMAN_TOKEN")); token != "" {
		refresh := strings.TrimSpace(os.Getenv("ARMAN_REFRESH_TOKEN"))
		email := strings.TrimSpace(os.Getenv("FXA_EMAIL"))
		creds := &fxa.SavedTokens{
			AccessToken:  token,
			RefreshToken: refresh,
			Scope:        "profile vpn",
			ObtainedAt:   time.Now().UTC(),
		}
		if err := saveTokensToStore(paths.Dir, email, creds); err != nil {
			fmt.Fprintf(os.Stderr, "error: save account token: %v\n", err)
			os.Exit(1)
		}
	}

	daemon, err := service.NewDaemon(paths, false)
	if err != nil {
		fmt.Fprintf(os.Stderr, "error: init daemon: %v\n", err)
		os.Exit(1)
	}
	daemon.UsePrivateDashboard()

	runErrCh := make(chan error, 1)
	go func() {
		runErrCh <- daemon.Run()
	}()

	sigCh := make(chan os.Signal, 1)
	signal.Notify(sigCh, os.Interrupt, syscall.SIGTERM)

	select {
	case err := <-runErrCh:
		if err != nil {
			logx.Error("vega arman headless exited err=%s", logx.Err(err))
			fmt.Fprintf(os.Stderr, "error: daemon exited: %v\n", err)
			os.Exit(1)
		}
	case sig := <-sigCh:
		logx.Info("vega arman headless shutting down signal=%s", sig)
		daemon.Shutdown()
		<-runErrCh
	}
}
