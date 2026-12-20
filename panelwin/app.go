package main

import (
	"context"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"syscall"
	"time"

	wailsrt "github.com/wailsapp/wails/v2/pkg/runtime"
)

type App struct {
	ctx        context.Context
	pyCmd      *exec.Cmd
	backendURL string
}

func NewApp() *App {
	return &App{
		backendURL: "http://127.0.0.1:8788",
	}
}

func findBackendScript() string {
	candidates := []string{
		filepath.Join("backend", "server.py"),
	}
	if exe, err := os.Executable(); err == nil {
		dir := filepath.Dir(exe)
		candidates = append(candidates,
			filepath.Join(dir, "backend", "server.py"),
			filepath.Join(dir, "..", "..", "backend", "server.py"),
		)
	}
	for _, p := range candidates {
		if _, err := os.Stat(p); err == nil {
			abs, err := filepath.Abs(p)
			if err == nil {
				return abs
			}
			return p
		}
	}
	return ""
}

func findPythonLauncher() (string, []string) {
	if p, err := exec.LookPath("py"); err == nil {
		return p, []string{"-3"}
	}
	if p, err := exec.LookPath("python"); err == nil {
		return p, nil
	}
	return "py", []string{"-3"}
}

func (a *App) startup(ctx context.Context) {
	a.ctx = ctx

	// Si ya hay un backend corriendo en 8788, lo reutiliza
	client := &http.Client{Timeout: 300 * time.Millisecond}
	if resp, err := client.Get(a.backendURL + "/api/health"); err == nil {
		resp.Body.Close()
		return
	}

	script := findBackendScript()
	if script == "" {
		return
	}

	exe, baseArgs := findPythonLauncher()
	args := append(baseArgs, script, "8788")
	cmd := exec.Command(exe, args...)
	cmd.Dir = filepath.Dir(script)
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
	if err := cmd.Start(); err == nil {
		a.pyCmd = cmd
		for i := 0; i < 20; i++ {
			if resp, err := client.Get(a.backendURL + "/api/health"); err == nil {
				resp.Body.Close()
				break
			}
			time.Sleep(100 * time.Millisecond)
		}
	}
}

func (a *App) shutdown(ctx context.Context) {
	if a.pyCmd != nil && a.pyCmd.Process != nil {
		_ = a.pyCmd.Process.Kill()
	}
}

func (a *App) GetBackendUrl() string {
	return a.backendURL
}

func (a *App) MinimizeWindow() {
	if a.ctx != nil {
		wailsrt.WindowMinimise(a.ctx)
	}
}

func (a *App) ToggleMaximizeWindow() {
	if a.ctx != nil {
		wailsrt.WindowToggleMaximise(a.ctx)
	}
}

func (a *App) CloseWindow() {
	if a.ctx != nil {
		wailsrt.Quit(a.ctx)
	}
}
