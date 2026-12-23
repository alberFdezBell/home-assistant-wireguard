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

                function isConfigElement(el) {
                    if (!el || el.id === 'ha-wg-switch-house') return false;
                    var propHref = (typeof el.href === 'string') ? el.href : '';
                    var attrHref = (el.getAttribute && (el.getAttribute('href') || el.getAttribute('data-panel'))) || '';
                    if (propHref.indexOf('/config') !== -1 || attrHref.indexOf('/config') !== -1 || attrHref === 'config') {
                        return true;
                    }
                    var tag = (el.tagName || '').toLowerCase();
                    if (tag === 'a' || tag === 'ha-md-list-item' || tag === 'ha-list-item' ||
                        tag === 'mwc-list-item' || tag === 'paper-icon-item' || tag === 'paper-item') {
                        var txt = (el.textContent || '').trim().toLowerCase();
                        if (txt.indexOf('configuración') !== -1 || txt.indexOf('configuracion') !== -1 || txt.indexOf('settings') !== -1) {
                            return true;
                        }
                    }
                    return false;
                }

                function findSettingsItem(root) {
                    if (!root) return null;
                    var direct = root.querySelector(
                        'a[href*="/config"], ha-md-list-item[href*="/config"], ha-list-item[href*="/config"], ' +
                        'mwc-list-item[href*="/config"], [data-panel="config"]'
                    );
                    if (direct) return direct;

                    var all = root.querySelectorAll('*');
                    for (var i = 0; i < all.length; i++) {
                        var el = all[i];
                        if (isConfigElement(el)) return el;
                        if (el.shadowRoot) {
                            var nested = findSettingsItem(el.shadowRoot);
                            if (nested) {
                                // If nested inside a list item, return the host list item when it's directly in root
                                return el.parentNode === root ? el : nested;
                            }
                        }
                    }
                    return null;
                }

                function createSwitchButton(sidebar) {
                    var btn = document.createElement('div');
                    btn.id = 'ha-wg-switch-house';
                    btn.setAttribute('role', 'button');
                    btn.setAttribute('tabindex', '0');
                    btn.style.cssText = 'display:flex !important;visibility:visible !important;opacity:1 !important;flex-shrink:0 !important;align-items:center;gap:16px;padding:0 16px;min-height:44px;height:44px;margin:2px 8px;border-radius:8px;color:var(--sidebar-text-color,var(--primary-text-color,#ffffff));font-size:14px;font-weight:500;cursor:pointer;box-sizing:border-box;width:calc(100% - 16px);user-select:none;z-index:10;';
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
                    return btn;
                }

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
                        if (existing && existing.closest && existing.closest('.menu')) {
                            existing.remove();
                            existing = null;
                        }

                        var settingsItem = findSettingsItem(sr);
                        if (!existing) {
                            if (settingsItem && settingsItem.parentNode) {
                                var btn = createSwitchButton(sidebar);
                                settingsItem.parentNode.insertBefore(btn, settingsItem);
                            } else {
                                var lists = sr.querySelectorAll('ha-md-list, ha-list, mwc-list, paper-listbox, .configuration-container');
                                if (lists.length > 0) {
                                    var targetList = lists[lists.length - 1];
                                    if (!targetList.closest || !targetList.closest('.menu')) {
                                        var fallbackBtn = createSwitchButton(sidebar);
                                        targetList.insertBefore(fallbackBtn, targetList.firstChild);
                                    }
                                }
                            }
                        } else {
                            if (settingsItem && settingsItem.parentNode && existing.nextElementSibling !== settingsItem) {
                                settingsItem.parentNode.insertBefore(existing, settingsItem);
                            }
                            var span = existing.querySelector('span');
                            if (span && span.textContent !== buttonLabel) {
                                span.textContent = buttonLabel;
                            }
                        }

                        if (!sidebar.__haHouseObserver) {
                            sidebar.__haHouseObserver = new MutationObserver(function() {
                                applySidebarPatch();
                            });
                            sidebar.__haHouseObserver.observe(sr, { childList: true, subtree: true });
                        }
                        return !!sr.getElementById('ha-wg-switch-house');
                    } catch (e) {
                        return false;
                    }
                }

                if (!applySidebarPatch()) {
                    var attempts = 0;
                    var timer = setInterval(function() {
                        attempts++;
                        if (applySidebarPatch() || attempts > 40) {
                            clearInterval(timer);
                        }
                    }, 350);
                }
            })();
        """.trimIndent()
    }
}
