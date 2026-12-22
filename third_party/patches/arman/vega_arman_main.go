package main

import (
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

const vegaAccountEmail = "mozilla-account@vega-local"

func main() {
	dataDir := flag.String("data-dir", "", "Data directory for Arman VPN core")
	socksAddr := flag.String("socks", config.DefaultProxyListen, "Loopback SOCKS5 listen address")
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

	// Optional Mozilla Account OAuth/session access token supplied by VEGA's Keystore+Tink Vault.
	// Never fabricated: if absent or rejected upstream, the real daemon reports an authentic error.
	if token := strings.TrimSpace(os.Getenv("ARMAN_TOKEN")); token != "" {
		store, err := accounts.OpenStore(paths.Dir)
		if err != nil {
			fmt.Fprintf(os.Stderr, "error: open accounts store: %v\n", err)
			os.Exit(1)
		}
		creds := &fxa.SavedTokens{
			AccessToken: token,
			ObtainedAt:  time.Now().UTC(),
		}
		existing, _ := store.List()
		updated := false
		for _, acc := range existing {
			if acc.Email == vegaAccountEmail {
				if err := store.SaveCredentials(acc.ID, creds); err != nil {
					fmt.Fprintf(os.Stderr, "error: update credentials: %v\n", err)
					os.Exit(1)
				}
				updated = true
				break
			}
		}
		if !updated {
			if _, _, err := store.Add(vegaAccountEmail, creds, time.Now().UTC()); err != nil {
				fmt.Fprintf(os.Stderr, "error: add account token: %v\n", err)
				os.Exit(1)
			}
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
