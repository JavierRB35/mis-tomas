# Pasos 1 y 4 de docs/PUBLICAR.md: crea la clave de firma (o usa la que ya haya) y guarda en GitHub lo necesario.
# Con -ConPermiso hace también el paso 3, para que GitHub publique solo, sin pasar por el ordenador.
# Lo ejecuta el dueño. La contraseña y el token los escribe él; no se enseñan ni se guardan en ningún archivo.
param([switch]$ConPermiso, [string]$Carpeta = "$HOME\AndroidSigning", [string]$Repo = 'JavierRB35/mis-tomas', [string]$Canal = 'JavierRB35/mis-tomas-updates')
$ErrorActionPreference = 'Stop'
$clave = Join-Path $Carpeta 'mistomas-release.p12'

function Leer([string]$texto) { [Net.NetworkCredential]::new('', (Read-Host $texto -AsSecureString)).Password }
function Comprobar([string]$que) { if ($LASTEXITCODE -ne 0) { throw "No se pudo: $que. No sigas y pide ayuda; se puede repetir desde el principio." } }

try {
    gh auth status *> $null; Comprobar 'entrar en GitHub (gh auth login)'

    if (Test-Path $clave) {
        Write-Host "`nYa existe la clave $clave. Se usará esa, sin cambiarla."
        $env:MT_PASS = Leer 'Contraseña de esa clave'
    } else {
        Write-Host "`nCONTRASEÑA. Elige una nueva, de 12 letras y números o más, sin acentos ni signos."
        Write-Host '   Guárdala antes en tu gestor de contraseñas: si se pierde, no podrás actualizar la app.'
        while ($true) {
            $env:MT_PASS = Leer 'Contraseña nueva (salen asteriscos)'
            if ($env:MT_PASS -cnotmatch '^[A-Za-z0-9]{12,}$') { Write-Host 'Tiene que tener 12 o más letras sin acentos y números.'; continue }
            if ((Leer 'Repítela') -ceq $env:MT_PASS) { break }
            Write-Host 'No coinciden. Otra vez.'
        }
        New-Item -ItemType Directory -Force $Carpeta | Out-Null
        keytool -genkeypair -keystore $clave -storetype PKCS12 -alias mistomas -keyalg RSA -keysize 4096 -validity 10950 `
            -dname 'CN=Mis Tomas' -storepass:env MT_PASS -keypass:env MT_PASS 2>&1 | Out-Null
        Comprobar 'crear la clave'
    }
    $datos = keytool -list -v -keystore $clave -alias mistomas -storepass:env MT_PASS 2>&1 | Out-String
    Comprobar 'abrir la clave (¿contraseña equivocada?)'
    if ($datos -notmatch 'SHA256:\s*((?:[0-9A-F]{2}:){31}[0-9A-F]{2})') { throw 'No se pudo leer la huella de la clave.' }
    $huella = $Matches[1]

    if ($ConPermiso) {
        Write-Host "`nPERMISO PARA PUBLICAR. Se abre GitHub en el navegador. En esa página:"
        Write-Host '   - Token name: mis-tomas-publicar      - Expiration: hasta un año (apunta la fecha)'
        Write-Host "   - Repository access: Only select repositories -> solo $($Canal.Split('/')[1])"
        Write-Host '   - Permissions: Contents -> Read and write. Ningún otro.'
        Write-Host '   - Generate token, y copia el texto que sale.'
        Start-Process 'https://github.com/settings/personal-access-tokens/new'
        while ($true) {
            $token = Leer 'Pega aquí el token (no se ve) y pulsa Intro'
            $env:GH_TOKEN = $token
            # Un blob suelto no aparece en ningún sitio: es la forma de saber si el token deja escribir.
            if ($token) { gh api "repos/$Canal/git/blobs" -f content=prueba *> $null }
            $vale = $token -and $LASTEXITCODE -eq 0
            $env:GH_TOKEN = $null
            if ($vale) { break }
            Write-Host "Ese token no permite escribir en $Canal. Revisa los permisos y pégalo otra vez (Ctrl+C para salir)."
        }
    }

    Write-Host "`nGuardando en GitHub..."
    [Convert]::ToBase64String([IO.File]::ReadAllBytes($clave)) | gh secret set KEYSTORE_BASE64 --repo $Repo; Comprobar 'guardar la clave'
    $env:MT_PASS | gh secret set STORE_PASSWORD --repo $Repo; Comprobar 'guardar la contraseña'
    $env:MT_PASS | gh secret set KEY_PASSWORD --repo $Repo; Comprobar 'guardar la contraseña'
    'mistomas' | gh secret set KEY_ALIAS --repo $Repo; Comprobar 'guardar el alias'
    if ($ConPermiso) { $token | gh secret set UPDATES_TOKEN --repo $Repo; Comprobar 'guardar el token' }
    gh variable set SIGNING_CERT_SHA256 --repo $Repo --body $huella; Comprobar 'guardar la huella'

    Write-Host "`nLISTO. Copia ahora este archivo a dos sitios fuera del ordenador (por ejemplo, dos memorias USB):"
    Write-Host "   $clave"
} finally {
    $env:MT_PASS = $null; $env:GH_TOKEN = $null; $token = $null
}
