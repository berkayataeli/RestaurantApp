# Walks a running instance through the main scenarios and prints every response
# (Windows PowerShell version of demo.sh).
# Usage: demo.cmd [-BaseUrl http://localhost:8080]
# Uses the dev seed data: restaurant 1 = Trattoria Roma (user roma), restaurant 2 = Anatolian Grill
# (user grill), customers john and jane. Every password is password123.
param([string]$BaseUrl = "http://localhost:8080")

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$script:Token = ""
$script:Failed = $false

# Sets $script:Status, $script:Body and $script:Headers
function Invoke-Api([string]$Method, [string]$Path, [string]$Json = "", [hashtable]$Extra = @{}) {
    $headers = @{}
    foreach ($key in $Extra.Keys) { $headers[$key] = $Extra[$key] }
    if ($script:Token) { $headers["Authorization"] = "Bearer $script:Token" }
    $params = @{ Method = $Method; Uri = "$BaseUrl$Path"; Headers = $headers; UseBasicParsing = $true }
    if ($Json) {
        $params.ContentType = "application/json"
        $params.Body = [System.Text.Encoding]::UTF8.GetBytes($Json)
    }
    try {
        $response = Invoke-WebRequest @params
        $script:Status = [int]$response.StatusCode
        $content = $response.Content
        if ($content -is [byte[]]) { $content = [System.Text.Encoding]::UTF8.GetString($content) }
        $script:Body = $content
        $script:Headers = $response.Headers
    } catch {
        $errorResponse = $_.Exception.Response
        if (-not $errorResponse) { throw }
        $script:Status = [int]$errorResponse.StatusCode
        $script:Body = if ($_.ErrorDetails -and $_.ErrorDetails.Message) { $_.ErrorDetails.Message } else { "" }
        if (-not $script:Body -and $errorResponse -is [System.Net.HttpWebResponse]) {
            # Windows PowerShell 5.1 leaves the error body in the response stream
            $stream = $errorResponse.GetResponseStream()
            if ($stream.CanSeek) { $stream.Position = 0 }
            $script:Body = (New-Object System.IO.StreamReader($stream, [System.Text.Encoding]::UTF8)).ReadToEnd()
        }
        $script:Headers = @{}
    }
}

function Step([string]$Description, [int]$Expected, [string]$Method, [string]$Path, [string]$Json = "", [hashtable]$Extra = @{}) {
    Invoke-Api $Method $Path $Json $Extra
    $mark = "ok"
    if ($script:Status -ne $Expected) { $mark = "UNEXPECTED, expected $Expected"; $script:Failed = $true }
    Write-Host "- $Description"
    $color = if ($mark -eq "ok") { "Gray" } else { "Red" }
    Write-Host "  $Method $Path  -> $($script:Status) ($mark)" -ForegroundColor $color
    foreach ($name in "Location", "Idempotent-Replayed") {
        if ($script:Headers -and $script:Headers[$name]) { Write-Host "  ${name}: $($script:Headers[$name])" }
    }
    if ($script:Body) { Write-Host "  $($script:Body)" }
    Write-Host ""
}

function Login-As([string]$Username) {
    $script:Token = ""
    Invoke-Api "POST" "/api/auth/login" ('{"username":"' + $Username + '","password":"password123"}')
    $script:Token = ($script:Body | ConvertFrom-Json).accessToken
}

function Anonymous { $script:Token = "" }

function Get-OrderId { return ($script:Body | ConvertFrom-Json).orderId }

try {
    Invoke-WebRequest "$BaseUrl/api/restaurants/1/menus/monday" -UseBasicParsing -TimeoutSec 5 | Out-Null
} catch {
    Write-Host "Application is not reachable at $BaseUrl. Start it first: run.cmd or mvnw.cmd spring-boot:run" -ForegroundColor Red
    exit 1
}

Write-Host "== 1. Menus are public, per restaurant, cached =="
Anonymous
Step "Trattoria Roma: 3 active dishes ('Old Lasagna' is inactive and hidden)" 200 GET "/api/restaurants/1/menus/monday"
Step "Anatolian Grill has its own Monday menu" 200 GET "/api/restaurants/2/menus/MONDAY"
Step "no Sunday menu" 404 GET "/api/restaurants/1/menus/sunday"

Write-Host "== 2. Login (JWT) =="
Step "wrong password" 401 POST "/api/auth/login" '{"username":"john","password":"nope"}'
Step "ordering without a token" 401 POST "/api/orders" '{"restaurantId":1,"items":[{"foodId":1,"quantity":1}]}'
Login-As "john"
Write-Host "- john logged in, token: $($script:Token.Substring(0, 24))..."
Write-Host ""

Write-Host "== 3. Idempotent order: the app retries, only one order is created =="
$key = "demo-" + [DateTimeOffset]::UtcNow.ToUnixTimeSeconds() + "-" + (Get-Random)
$order = '{"restaurantId":1,"items":[{"foodId":1,"quantity":2},{"foodId":2,"quantity":1}]}'
Step "john orders 2 x Arancini (7.50) + 1 x Margherita (12.00) = 27.00" 201 POST "/api/orders" $order @{ "Idempotency-Key" = $key }
$orderId = Get-OrderId
Step "same request retried with the same key: original order returned, nothing created" 200 POST "/api/orders" $order @{ "Idempotency-Key" = $key }
Step "same key with a different order" 422 POST "/api/orders" '{"restaurantId":1,"items":[{"foodId":3,"quantity":1}]}' @{ "Idempotency-Key" = $key }

Write-Host "== 4. Who sees what =="
Step "john sees his order (customer view)" 200 GET "/api/orders/$orderId"
Login-As "roma"
Step "Trattoria Roma sees it with kitchen priority and the customer's delivered-order count" 200 GET "/api/orders/$orderId"
Step "Trattoria Roma dashboard: own PREPARING orders, newest first (restaurantId=2 is ignored)" 200 GET "/api/orders?status=PREPARING&restaurantId=2&size=3"
Login-As "grill"
Step "Anatolian Grill cannot see another restaurant's order" 404 GET "/api/orders/$orderId"

Write-Host "== 5. Status flow PREPARING -> DELIVERING -> DELIVERED =="
Login-As "john"
Step "the customer cannot move the order forward" 403 PATCH "/api/orders/$orderId/status" '{"status":"DELIVERING"}'
Login-As "roma"
Step "kitchen hands it to the courier" 204 PATCH "/api/orders/$orderId/status" '{"status":"DELIVERING"}'
Step "delivered; the customer's order count goes up" 204 PATCH "/api/orders/$orderId/status" '{"status":"DELIVERED"}'
Step "a delivered order cannot be cancelled" 409 PATCH "/api/orders/$orderId/status" '{"status":"CANCELLED"}'

Write-Host "== 6. Menu management: changes are visible at once despite the cache =="
Anonymous
Step "menu is now cached; Margherita costs 12.00" 200 GET "/api/restaurants/1/menus/monday"
Login-As "grill"
Step "another restaurant cannot change Trattoria Roma's food" 403 PATCH "/api/restaurants/1/foods/2" '{"price":1.00}'
Login-As "roma"
Step "Trattoria Roma raises the Margherita price to 13.50" 200 PATCH "/api/restaurants/1/foods/2" '{"price":13.50}'
Anonymous
Step "the menu shows 13.50 immediately (cache entry evicted after commit)" 200 GET "/api/restaurants/1/menus/monday"
Login-As "roma"
Step "price set back to 12.00 so the demo can be run again" 200 PATCH "/api/restaurants/1/foods/2" '{"price":12.00}'

Write-Host "== 7. Invalid requests are rejected =="
Login-As "john"
Step "food 5 belongs to another restaurant" 422 POST "/api/orders" '{"restaurantId":1,"items":[{"foodId":5,"quantity":1}]}'
Step "quantity must be at least 1" 400 POST "/api/orders" '{"restaurantId":1,"items":[{"foodId":1,"quantity":0}]}'

Write-Host "== 8. Two concurrent updates of the same order: exactly one wins =="
Invoke-Api POST "/api/orders" '{"restaurantId":1,"items":[{"foodId":3,"quantity":1}]}'
$raceOrder = Get-OrderId
Login-As "roma"
Add-Type -AssemblyName System.Net.Http
$client = New-Object System.Net.Http.HttpClient
$tasks = [System.Threading.Tasks.Task[]]@(1..2 | ForEach-Object {
    $request = New-Object System.Net.Http.HttpRequestMessage ([System.Net.Http.HttpMethod]::new("PATCH")), "$BaseUrl/api/orders/$raceOrder/status"
    $request.Headers.Authorization = New-Object System.Net.Http.Headers.AuthenticationHeaderValue "Bearer", $script:Token
    $request.Content = New-Object System.Net.Http.StringContent '{"status":"DELIVERING"}', ([System.Text.Encoding]::UTF8), "application/json"
    $client.SendAsync($request)
})
[System.Threading.Tasks.Task]::WaitAll($tasks)
$results = ($tasks | ForEach-Object { [int]$_.Result.StatusCode } | Sort-Object) -join " "
$client.Dispose()
Write-Host "- two PATCH DELIVERING requests at the same time on order $raceOrder"
Write-Host "  -> $results (expect one 204 and one 409)"
if ($results -ne "204 409") { $script:Failed = $true }
Write-Host ""

if ($script:Failed) {
    Write-Host "Demo finished with UNEXPECTED responses (see above)." -ForegroundColor Red
    exit 1
}
Write-Host "Demo finished: every response was as expected." -ForegroundColor Green
