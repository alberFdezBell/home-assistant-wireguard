package io.homeassistant.companion.android.wireguard.ui

import android.webkit.JavascriptInterface
import org.json.JSONObject

/**
 * JavaScript bridge exposed as `window.haHouseSwitcher` on the frontend WebView.
 */
class HouseSwitcherJsInterface(private val onOpenHouseSwitcher: () -> Unit) {
    @JavascriptInterface
    fun openHouseSwitcher() {
        onOpenHouseSwitcher()
    }
}

/**
 * Builds idempotent JavaScript that customizes the Home Assistant WebView sidebar (`ha-sidebar`)
 * when 2 or more servers are configured:
 * - Replaces the top "Home Assistant" title with [serverName].
 * - Inserts a "Cambiar de casa" item with a house icon right above Settings (`/config`).
 */
object SidebarHouseSwitcherInjector {

    fun buildScript(serverName: String, buttonLabel: String): String {
        val quotedName = JSONObject.quote(serverName)
        val quotedLabel = JSONObject.quote(buttonLabel)

        return """
            (function() {
                var serverName = $quotedName;
                var buttonLabel = $quotedLabel;

                function applySidebarPatch() {
                    try {
                        var ha = document.querySelector('body > home-assistant');
                        if (!ha || !ha.shadowRoot) return false;
                        var main = ha.shadowRoot.querySelector('home-assistant-main');
                        if (!main || !main.shadowRoot) return false;
                        var sidebar = main.shadowRoot.querySelector('ha-sidebar');
                        if (!sidebar || !sidebar.shadowRoot) return false;

                        var sr = sidebar.shadowRoot;
                        var titleEl = sr.querySelector('.menu .title, .title');
                        if (titleEl && titleEl.textContent !== serverName) {
                            titleEl.textContent = serverName;
                        }

                        var existing = sr.getElementById('ha-wg-switch-house');
                        var settingsLink = sr.querySelector('a[href="/config"], a[href^="/config?"]');
                        if (settingsLink && settingsLink.parentElement) {
                            if (!existing) {
                                var btn = document.createElement('a');
                                btn.id = 'ha-wg-switch-house';
                                btn.href = 'javascript:void(0)';
                                btn.setAttribute('role', 'option');
                                btn.style.cssText = 'display:flex;align-items:center;gap:16px;padding:0 16px;height:40px;margin:4px 8px;border-radius:8px;text-decoration:none;color:var(--sidebar-text-color,var(--primary-text-color));font-size:14px;font-weight:500;cursor:pointer;box-sizing:border-box;';
                                btn.innerHTML = '<svg viewBox="0 0 24 24" width="24" height="24" style="flex-shrink:0;fill:var(--sidebar-icon-color,currentColor);opacity:0.87;"><path d="M10,20V14H14V20H19V12H22L12,3L2,12H5V20H10Z"/></svg><span style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;"></span>';
                                btn.querySelector('span').textContent = buttonLabel;
                                btn.addEventListener('click', function(e) {
                                    e.preventDefault();
                                    e.stopPropagation();
                                    try {
                                        sidebar.dispatchEvent(new CustomEvent('hass-close-menu', { bubbles: true, composed: true }));
                                    } catch (_) {}
                                    if (window.haHouseSwitcher && window.haHouseSwitcher.openHouseSwitcher) {
                                        window.haHouseSwitcher.openHouseSwitcher();
                                    }
                                });
                                settingsLink.parentElement.insertBefore(btn, settingsLink);
                            } else {
                                var span = existing.querySelector('span');
                                if (span && span.textContent !== buttonLabel) {
                                    span.textContent = buttonLabel;
                                }
                            }
                        }

                        if (!sidebar.__haHouseObserver) {
                            sidebar.__haHouseObserver = new MutationObserver(function() {
                                applySidebarPatch();
                            });
                            sidebar.__haHouseObserver.observe(sr, { childList: true, subtree: true });
                        }
                        return true;
                    } catch (e) {
                        return false;
                    }
                }

                if (!applySidebarPatch()) {
                    var attempts = 0;
                    var timer = setInterval(function() {
                        attempts++;
                        if (applySidebarPatch() || attempts > 20) {
                            clearInterval(timer);
                        }
                    }, 350);
                }
            })();
        """.trimIndent()
    }
}
