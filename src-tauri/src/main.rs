#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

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


use std::fs;
use std::path::{Component, Path, PathBuf};
use tauri::Manager;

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

fn main() {
    tauri::Builder::default()
        .invoke_handler(tauri::generate_handler![read_cache_file, write_cache_file, open_external_url])
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}
