#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use serde::Serialize;
use std::fs;
use std::path::{Component, Path, PathBuf};
use tauri::Manager;

#[tauri::command]
fn open_external_url(url: String) -> Result<(), String> {
    if !url.starts_with("https://") && !url.starts_with("http://") {
        return Err("Only http/https URLs are allowed".to_string());
    }
    #[cfg(target_os = "windows")]
    {
        use std::os::windows::process::CommandExt;
        const CREATE_NO_WINDOW: u32 = 0x08000000;
        std::process::Command::new("rundll32")
            .args(["url.dll,FileProtocolHandler", &url])
            .creation_flags(CREATE_NO_WINDOW)
            .spawn()
            .map_err(|e| format!("Failed to open browser: {}", e))?;
    }
    #[cfg(target_os = "macos")]
    {
        std::process::Command::new("open")
            .arg(&url)
            .spawn()
            .map_err(|e| format!("Failed to open browser: {}", e))?;
    }
    #[cfg(target_os = "linux")]
    {
        std::process::Command::new("xdg-open")
            .arg(&url)
            .spawn()
            .map_err(|e| format!("Failed to open browser: {}", e))?;
    }
    Ok(())
}

fn resolve_cache_path(app: &tauri::AppHandle, rel_path: &str) -> Result<PathBuf, String> {
    let base = app
        .path()
        .app_data_dir()
        .map_err(|e| format!("Failed to resolve app_data_dir: {}", e))?
        .join("medspire_cache");

    let mut clean = PathBuf::new();
    for comp in Path::new(rel_path).components() {
        match comp {
            Component::Normal(seg) => clean.push(seg),
            Component::CurDir => {}
            _ => return Err("Invalid relative cache path".to_string()),
        }
    }
    if clean.as_os_str().is_empty() {
        return Err("Empty relative cache path".to_string());
    }
    Ok(base.join(clean))
}

#[tauri::command]
fn read_cache_file(app: tauri::AppHandle, rel_path: String) -> Result<String, String> {
    let target = resolve_cache_path(&app, &rel_path)?;
    fs::read_to_string(&target).map_err(|e| format!("Read failed: {}", e))
}

#[tauri::command]
fn write_cache_file(app: tauri::AppHandle, rel_path: String, content: String) -> Result<(), String> {
    let target = resolve_cache_path(&app, &rel_path)?;
    if let Some(parent) = target.parent() {
        fs::create_dir_all(parent).map_err(|e| format!("Mkdir failed: {}", e))?;
    }
    fs::write(&target, content.as_bytes()).map_err(|e| format!("Write failed: {}", e))
}

// =========================================================================
// FOCUS MODE: WINDOWS WHITELIST PICKERS & SYSTEM BLOCKER (v1.5.1)
// =========================================================================

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct OpenWindowInfo {
    exe: String,
    title: String,
    display_name: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct InstalledAppInfo {
    exe: String,
    display_name: String,
}

const SAFETY_EXES: &[&str] = &[
    "medspire.exe",
    "explorer.exe",
    "taskmgr.exe",
    "shellexperiencehost.exe",
    "searchhost.exe",
    "startmenuexperiencehost.exe",
    "lockapp.exe",
    "dwm.exe",
    "ctfmon.exe",
    "textinputhost.exe",
    "systemsettings.exe",
];

fn is_safety_exe(exe_lower: &str) -> bool {
    SAFETY_EXES.iter().any(|&s| s == exe_lower)
}

#[cfg(target_os = "windows")]
mod win_focus {
    use super::{is_safety_exe, InstalledAppInfo, OpenWindowInfo};
    use std::collections::HashSet;
    use std::ffi::c_void;
    use std::path::{Path, PathBuf};
    use std::sync::atomic::{AtomicBool, Ordering};
    use std::sync::{Mutex, OnceLock};
    use std::time::Duration;
    use tauri::Manager;

    type HWND = *mut c_void;
    type HANDLE = *mut c_void;
    type BOOL = i32;
    type LPARAM = isize;

    const PROCESS_QUERY_LIMITED_INFORMATION: u32 = 0x1000;
    const SW_MINIMIZE: i32 = 6;
    const SW_RESTORE: i32 = 9;
    const OFN_FILEMUSTEXIST: u32 = 0x00001000;
    const OFN_PATHMUSTEXIST: u32 = 0x00000800;
    const OFN_NODEREFERENCELINKS: u32 = 0x00100000;

    #[repr(C)]
    struct OpenFileNameW {
        l_struct_size: u32,
        hwnd_owner: HWND,
        h_instance: HANDLE,
        lpstr_filter: *const u16,
        lpstr_custom_filter: *mut u16,
        n_max_cust_filter: u32,
        n_filter_index: u32,
        lpstr_file: *mut u16,
        n_max_file: u32,
        lpstr_file_title: *mut u16,
        n_max_file_title: u32,
        lpstr_initial_dir: *const u16,
        lpstr_title: *const u16,
        flags: u32,
        n_file_offset: u16,
        n_file_extension: u16,
        lpstr_def_ext: *const u16,
        l_cust_data: isize,
        lpfn_hook: *const c_void,
        lp_template_name: *const u16,
        pv_reserved: *mut c_void,
        dw_reserved: u32,
        flags_ex: u32,
    }

    #[link(name = "user32")]
    extern "system" {
        fn EnumWindows(cb: extern "system" fn(HWND, LPARAM) -> BOOL, lparam: LPARAM) -> BOOL;
        fn IsWindowVisible(hwnd: HWND) -> BOOL;
        fn GetWindowTextLengthW(hwnd: HWND) -> i32;
        fn GetWindowTextW(hwnd: HWND, buf: *mut u16, max_count: i32) -> i32;
        fn GetForegroundWindow() -> HWND;
        fn GetWindowThreadProcessId(hwnd: HWND, lpdw_pid: *mut u32) -> u32;
        fn ShowWindow(hwnd: HWND, cmd: i32) -> BOOL;
        fn SetForegroundWindow(hwnd: HWND) -> BOOL;
    }

    #[link(name = "kernel32")]
    extern "system" {
        fn OpenProcess(access: u32, inherit: BOOL, pid: u32) -> HANDLE;
        fn CloseHandle(handle: HANDLE) -> BOOL;
        fn QueryFullProcessImageNameW(
            h_process: HANDLE,
            flags: u32,
            exe_name: *mut u16,
            size: *mut u32,
        ) -> BOOL;
    }

    #[link(name = "comdlg32")]
    extern "system" {
        fn GetOpenFileNameW(ofn: *mut OpenFileNameW) -> BOOL;
    }

    fn get_window_title(hwnd: HWND) -> String {
        unsafe {
            let len = GetWindowTextLengthW(hwnd);
            if len <= 0 {
                return String::new();
            }
            let mut buf = vec![0u16; (len as usize) + 1];
            let read = GetWindowTextW(hwnd, buf.as_mut_ptr(), buf.len() as i32);
            if read <= 0 {
                return String::new();
            }
            String::from_utf16_lossy(&buf[..read as usize]).trim().to_string()
        }
    }

    fn get_hwnd_exe_name(hwnd: HWND) -> Option<String> {
        unsafe {
            let mut pid: u32 = 0;
            GetWindowThreadProcessId(hwnd, &mut pid);
            if pid == 0 {
                return None;
            }
            let h = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
            if h.is_null() {
                return None;
            }
            let mut buf = vec![0u16; 1024];
            let mut size = buf.len() as u32;
            let ok = QueryFullProcessImageNameW(h, 0, buf.as_mut_ptr(), &mut size);
            CloseHandle(h);
            if ok == 0 || size == 0 {
                return None;
            }
            let full = String::from_utf16_lossy(&buf[..size as usize]);
            Path::new(&full)
                .file_name()
                .and_then(|s| s.to_str())
                .map(|s| s.to_string())
        }
    }

    extern "system" fn enum_windows_cb(hwnd: HWND, lparam: LPARAM) -> BOOL {
        unsafe {
            if IsWindowVisible(hwnd) == 0 {
                return 1;
            }
            let title = get_window_title(hwnd);
            if title.is_empty() {
                return 1;
            }
            if let Some(exe) = get_hwnd_exe_name(hwnd) {
                let exe_lower = exe.to_lowercase();
                if is_safety_exe(&exe_lower) {
                    return 1;
                }
                let list = &mut *(lparam as *mut Vec<OpenWindowInfo>);
                if !list.iter().any(|x| x.exe.eq_ignore_ascii_case(&exe)) {
                    let display_name = exe.strip_suffix(".exe")
                        .or_else(|| exe.strip_suffix(".EXE"))
                        .unwrap_or(&exe)
                        .to_string();
                    list.push(OpenWindowInfo {
                        exe,
                        title,
                        display_name,
                    });
                }
            }
            1
        }
    }

    pub fn list_open_windows() -> Vec<OpenWindowInfo> {
        let mut out: Vec<OpenWindowInfo> = Vec::new();
        unsafe {
            EnumWindows(enum_windows_cb, &mut out as *mut _ as LPARAM);
        }
        out.sort_by(|a, b| a.display_name.to_lowercase().cmp(&b.display_name.to_lowercase()));
        out
    }

    fn walk_lnk_dir(dir: &Path, out: &mut Vec<InstalledAppInfo>, seen: &mut HashSet<String>) {
        let entries = match std::fs::read_dir(dir) {
            Ok(e) => e,
            Err(_) => return,
        };
        for entry in entries.flatten() {
            let p = entry.path();
            if p.is_dir() {
                walk_lnk_dir(&p, out, seen);
            } else if p.extension().and_then(|s| s.to_str()).map(|s| s.eq_ignore_ascii_case("lnk")).unwrap_or(false) {
                if let Some(stem) = p.file_stem().and_then(|s| s.to_str()) {
                    let clean = stem.trim().to_string();
                    if clean.is_empty() || clean.to_lowercase().contains("uninstall") || clean.to_lowercase().contains("卸载") {
                        continue;
                    }
                    let key = clean.to_lowercase();
                    if seen.insert(key) {
                        out.push(InstalledAppInfo {
                            exe: format!("{}.exe", clean.to_lowercase().replace(' ', "")),
                            display_name: clean,
                        });
                    }
                }
            }
        }
    }

    pub fn list_installed_apps() -> Vec<InstalledAppInfo> {
        let mut out = Vec::new();
        let mut seen = HashSet::new();
        let mut dirs: Vec<PathBuf> = Vec::new();
        if let Ok(pd) = std::env::var("ProgramData") {
            dirs.push(Path::new(&pd).join("Microsoft\\Windows\\Start Menu\\Programs"));
        }
        if let Ok(ad) = std::env::var("APPDATA") {
            dirs.push(Path::new(&ad).join("Microsoft\\Windows\\Start Menu\\Programs"));
        }
        for d in dirs {
            walk_lnk_dir(&d, &mut out, &mut seen);
        }
        out.sort_by(|a, b| a.display_name.to_lowercase().cmp(&b.display_name.to_lowercase()));
        out.truncate(200);
        out
    }

    pub fn get_browser_domain() -> Option<String> {
        let wins = list_open_windows();
        for w in wins {
            let el = w.exe.to_lowercase();
            if el == "chrome.exe" || el == "msedge.exe" || el == "firefox.exe" || el == "brave.exe" {
                let lower = w.title.to_lowercase();
                for token in lower.split(|c: char| c.is_whitespace() || c == '-' || c == '|' || c == '—' || c == '/') {
                    let t = token.trim().trim_matches('.');
                    if t.contains('.') && t.len() >= 4 && !t.ends_with(".exe") {
                        return Some(t.to_string());
                    }
                }
            }
        }
        None
    }

    pub fn pick_exe_file() -> Option<String> {
        unsafe {
            let mut file_buf = vec![0u16; 1024];
            let filter: Vec<u16> = "Applications (*.exe;*.lnk)\0*.exe;*.lnk\0All Files (*.*)\0*.*\0\0"
                .encode_utf16()
                .collect();
            let title: Vec<u16> = "Select allowed application\0".encode_utf16().collect();
            let mut ofn = OpenFileNameW {
                l_struct_size: std::mem::size_of::<OpenFileNameW>() as u32,
                hwnd_owner: std::ptr::null_mut(),
                h_instance: std::ptr::null_mut(),
                lpstr_filter: filter.as_ptr(),
                lpstr_custom_filter: std::ptr::null_mut(),
                n_max_cust_filter: 0,
                n_filter_index: 1,
                lpstr_file: file_buf.as_mut_ptr(),
                n_max_file: file_buf.len() as u32,
                lpstr_file_title: std::ptr::null_mut(),
                n_max_file_title: 0,
                lpstr_initial_dir: std::ptr::null(),
                lpstr_title: title.as_ptr(),
                flags: OFN_FILEMUSTEXIST | OFN_PATHMUSTEXIST | OFN_NODEREFERENCELINKS,
                n_file_offset: 0,
                n_file_extension: 0,
                lpstr_def_ext: std::ptr::null(),
                l_cust_data: 0,
                lpfn_hook: std::ptr::null(),
                lp_template_name: std::ptr::null(),
                pv_reserved: std::ptr::null_mut(),
                dw_reserved: 0,
                flags_ex: 0,
            };
            if GetOpenFileNameW(&mut ofn) == 0 {
                return None;
            }
            let end = file_buf.iter().position(|&c| c == 0).unwrap_or(file_buf.len());
            let selected = String::from_utf16_lossy(&file_buf[..end]);
            let p = Path::new(&selected);
            let name = p.file_name()?.to_str()?;
            if name.to_lowercase().ends_with(".lnk") {
                Some(format!("{}.exe", p.file_stem()?.to_str()?.to_lowercase()))
            } else {
                Some(name.to_string())
            }
        }
    }

    struct BlockerConfig {
        apps: HashSet<String>,
        domains: Vec<String>,
    }

    static BLOCKING_ACTIVE: AtomicBool = AtomicBool::new(false);
    static THREAD_SPAWNED: AtomicBool = AtomicBool::new(false);
    static CONFIG: OnceLock<Mutex<BlockerConfig>> = OnceLock::new();

    fn config_lock() -> &'static Mutex<BlockerConfig> {
        CONFIG.get_or_init(|| {
            Mutex::new(BlockerConfig {
                apps: HashSet::new(),
                domains: Vec::new(),
            })
        })
    }

    pub fn set_blocking_state(app: tauri::AppHandle, active: bool, apps: Vec<String>, domains: Vec<String>) {
        if let Ok(mut cfg) = config_lock().lock() {
            cfg.apps = apps.into_iter().map(|s| s.trim().to_lowercase()).filter(|s| !s.is_empty()).collect();
            cfg.domains = domains.into_iter().map(|s| s.trim().to_lowercase()).filter(|s| !s.is_empty()).collect();
        }
        BLOCKING_ACTIVE.store(active, Ordering::SeqCst);

        if active && !THREAD_SPAWNED.swap(true, Ordering::SeqCst) {
            std::thread::spawn(move || {
                loop {
                    std::thread::sleep(Duration::from_millis(1000));
                    if !BLOCKING_ACTIVE.load(Ordering::SeqCst) {
                        continue;
                    }
                    let fg = unsafe { GetForegroundWindow() };
                    if fg.is_null() {
                        continue;
                    }
                    let exe = match get_hwnd_exe_name(fg) {
                        Some(e) => e,
                        None => continue,
                    };
                    let exe_lower = exe.to_lowercase();
                    if is_safety_exe(&exe_lower) {
                        continue;
                    }
                    let (allowed_app, domain_list) = match config_lock().lock() {
                        Ok(cfg) => (cfg.apps.contains(&exe_lower), cfg.domains.clone()),
                        Err(_) => continue,
                    };
                    let mut should_block = !allowed_app;
                    if (exe_lower == "chrome.exe" || exe_lower == "msedge.exe") && !allowed_app && !domain_list.is_empty() {
                        let title_lower = get_window_title(fg).to_lowercase();
                        if domain_list.iter().any(|d| title_lower.contains(d.as_str())) {
                            should_block = false;
                        }
                    }
                    if should_block {
                        unsafe {
                            ShowWindow(fg, SW_MINIMIZE);
                        }
                        if let Some(win) = app.get_webview_window("main") {
                            let _ = win.unminimize();
                            let _ = win.set_focus();
                            if let Ok(hwnd_res) = win.hwnd() {
                                unsafe {
                                    ShowWindow(hwnd_res.0 as HWND, SW_RESTORE);
                                    SetForegroundWindow(hwnd_res.0 as HWND);
                                }
                            }
                        }
                    }
                }
            });
        }
    }
}

#[tauri::command]
fn focus_list_open_windows() -> Vec<OpenWindowInfo> {
    #[cfg(target_os = "windows")]
    {
        return win_focus::list_open_windows();
    }
    #[cfg(not(target_os = "windows"))]
    {
        Vec::new()
    }
}

#[tauri::command]
fn focus_list_installed_apps() -> Vec<InstalledAppInfo> {
    #[cfg(target_os = "windows")]
    {
        return win_focus::list_installed_apps();
    }
    #[cfg(not(target_os = "windows"))]
    {
        Vec::new()
    }
}

#[tauri::command]
fn focus_get_browser_domain() -> Option<String> {
    #[cfg(target_os = "windows")]
    {
        return win_focus::get_browser_domain();
    }
    #[cfg(not(target_os = "windows"))]
    {
        None
    }
}

#[tauri::command]
fn focus_pick_exe_file() -> Option<String> {
    #[cfg(target_os = "windows")]
    {
        return win_focus::pick_exe_file();
    }
    #[cfg(not(target_os = "windows"))]
    {
        None
    }
}

#[tauri::command]
fn focus_set_blocking_state(
    app: tauri::AppHandle,
    active: bool,
    apps: Vec<String>,
    domains: Vec<String>,
) -> Result<(), String> {
    #[cfg(target_os = "windows")]
    {
        win_focus::set_blocking_state(app, active, apps, domains);
    }
    #[cfg(not(target_os = "windows"))]
    {
        let _ = (app, active, apps, domains);
    }
    Ok(())
}

fn main() {
    tauri::Builder::default()
        .invoke_handler(tauri::generate_handler![
            read_cache_file,
            write_cache_file,
            open_external_url,
            focus_list_open_windows,
            focus_list_installed_apps,
            focus_get_browser_domain,
            focus_pick_exe_file,
            focus_set_blocking_state
        ])
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}
