#include <Arduino.h>

#include "board_config.h"
#include "display_driver.h"
#include "input_buttons.h"
#include "ui_lily.h"
#include "game_snake.h"
#include "game_doom.h"

#include "obd_usb.h"

namespace {

ScreenId g_screen = ScreenId::MAIN_MENU;
uint8_t g_menuIdx = 0; // Por defecto siempre seleccionada Temperatura (0)

void renderActiveScreen() {
  if (g_screen == ScreenId::SNAKE) {
    snakeRenderFull();
  } else if (g_screen == ScreenId::DOOM) {
    doomRenderFull();
  } else {
    uiLilyRenderFull(g_screen, g_menuIdx, true);
  }
}

void handleButtonEvent(int pin) {
  if (pin < 0) return;
  Serial.printf("[BTN] GPIO %d\n", pin);

  // Atajos globales en cualquier pantalla o juego
  if (pin == BTN_MENU) {
    displayToggleTheme();
    uiLilyPushChat(g_usePinkTheme ? "Tema: Rosa Lily." : "Tema: Verde Matrix.", false);
    renderActiveScreen();
    return;
  }
  if (pin == BTN_OPTION) {
    displayFlipRotation();
    renderActiveScreen();
    return;
  }

  // Enrutamiento por módulo activo
  if (g_screen == ScreenId::DOOM) {
    if (doomHandleButton(pin)) {
      g_screen = ScreenId::MAIN_MENU;
      renderActiveScreen();
    }
    return;
  }

  if (g_screen == ScreenId::SNAKE) {
    if (snakeHandleButton(pin)) {
      g_screen = ScreenId::MAIN_MENU;
      renderActiveScreen();
    }
    return;
  }

  const ScreenId prev = g_screen;
  uiLilyHandleButton(g_screen, g_menuIdx, pin);
  if (g_screen == ScreenId::SNAKE && prev != ScreenId::SNAKE) {
    snakeStart();
  } else if (g_screen == ScreenId::DOOM && prev != ScreenId::DOOM) {
    doomStart();
  }
}

} // namespace

void setup() {
  Serial.begin(115200);
  delay(200);
  Serial.println(F("========================================="));
  Serial.println(F("  lilyxm7 v2.0-OTG - OBD-II Vitara"));
  Serial.printf("  Compilacion: %s %s\n", __DATE__, __TIME__);
  Serial.println(F("========================================="));

  obdUsbInit();
  inputButtonsInit();
  displayInit();
  uiLilyShowSplash();
  uiLilyInit();
  renderActiveScreen();
}

void loop() {
  obdUsbTick();
  handleButtonEvent(inputButtonsPoll());

  if (g_screen == ScreenId::DOOM) {
    doomTick();
    return;
  }
  if (g_screen == ScreenId::SNAKE) {
    snakeTick();
    return;
  }

  uiLilyTick(g_screen, g_menuIdx);
  delay(15);
}
