$ErrorActionPreference = 'Stop'
$fixtureBackend = Join-Path (Split-Path $PSScriptRoot) 'ruoyi-vue-pro-master-jdk17'
$source = [IO.File]::ReadAllText((Join-Path $fixtureBackend 'script/qgq-local/initialize-ticket-schema.ps1'))
$tokens=$null; $errors=$null
$ast = [Management.Automation.Language.Parser]::ParseInput($source,[ref]$tokens,[ref]$errors)
if ($errors.Count) { throw ($errors -join "`n") }
$function = $ast.Find({param($n) $n -is [Management.Automation.Language.FunctionDefinitionAst] -and $n.Name -eq 'Docker-Call'},$true)
$mock = @'
function Docker-Call([string[]]$Arguments,[string]$InputText) {
    if ($Arguments[0] -eq 'inspect') {
        $project='qgq-ticket-local'; if ($scenario -eq 'wrong-container') { $project='another-project' }
        return ('[' + (@{Id='fixture-mysql';Config=@{Labels=@{'com.docker.compose.project'=$project;'com.docker.compose.service'='mysql'}}} | ConvertTo-Json -Depth 6 -Compress) + ']')
    }
    if ($Arguments[0] -ne 'exec' -or $Arguments -notcontains '--database=qgq_ticket_dev' -or $Arguments -contains 'root') { throw 'Unscoped command.' }
    if ($InputText -match 'SET @ticket_menu=') {
        if($InputText -match '(?i)(INSERT INTO|UPDATE|DELETE FROM) system_(role|user)_') { throw 'Menu registration must not grant permissions.' }
        return ''
    }
    if ($InputText -eq 'SELECT DATABASE();') { if ($scenario -eq 'wrong-database') { return 'another_db' }; return 'qgq_ticket_dev' }
    if ($InputText -eq 'SELECT owner FROM _qgq_storage_owner WHERE id=1;') { if ($scenario -eq 'wrong-owner') { return 'other' }; return 'fixture-owner' }
    if ($InputText -match '^SELECT COUNT\(\*\) FROM ticket_channel WHERE appid=') { if ($scenario -eq 'other-tenant') {return '1'}; return '0' }
    if ($InputText -match '^START TRANSACTION;') {
        if ($InputText -notmatch 'INSERT IGNORE INTO ticket_channel' -or $InputText -notmatch "WHERE tenant_id=1 AND appid='wx0000000000000000'" -or $InputText -match 'UPDATE ticket_channel SET name=') { throw 'Local channel must preserve other apps and existing display names.' }
        $mutations.Add($InputText)
        return 'wx0000000000000000|QGQ_WX_SECRET_WX0000000000000000|1'
    }
    if ($InputText -match "information_schema.columns.*TABLE_NAME='(ticket_[a-z_]+)'") { return ($columns[$matches[1]] -join "`n") }
    if ($InputText -match '^ALTER TABLE `(ticket_[a-z_]+)` ADD COLUMN `([a-z_]+)` ') {
        $columns[$matches[1]] += @($matches[2]); $mutations.Add($InputText); return ''
    }
    if ($InputText -match '^CREATE TABLE IF NOT EXISTS (ticket_[a-z_]+)') {
        $columns[$matches[1]] = $full[$matches[1]]; $mutations.Add($InputText); return ''
    }
    throw 'Unexpected database operation.'
}
'@
$source = $source.Remove($function.Extent.StartOffset,$function.Extent.EndOffset-$function.Extent.StartOffset).Insert($function.Extent.StartOffset,$mock)
$source = $source.Replace('$backendRoot = (Resolve-Path (Join-Path $PSScriptRoot ''../..'')).Path','$backendRoot = $fixtureBackend')
$source = $source.Replace('$state = Get-Content -LiteralPath $statePath -Raw -Encoding utf8 | ConvertFrom-Json','$state = $fixtureState')
$script = [scriptblock]::Create($source)
$full = @{
    ticket_goods = 'id tenant_id channel_id name cover_url description dimensions enabled'
    ticket_goods_variant = 'id tenant_id channel_id goods_id product_id spec_values active variant_enabled'
    ticket_channel = 'id tenant_id name appid secret_env pay_app_key banner_url theme_color enabled'
    ticket_identity = 'id tenant_id channel_id openid mobile country_code phone_verified_at'
    ticket_product = 'id tenant_id channel_id name cover_url description session_label price stock held sold enabled scheduled area_name unit adult_count discount_count eligibility experience'
    ticket_schedule = 'id tenant_id channel_id product_id performance_date session_time price stock held sold sale_end_at enabled'
    ticket_support = 'id tenant_id channel_id name kind contact_value sort_order enabled'
    ticket_order = 'id tenant_id channel_id identity_id product_id product_name session_label quantity amount request_key pay_app_key pay_channel_id appid pay_order_id pickup_type pickup_suffix status picked_up simulated_payment created_at expires_at synced_at paid_at picked_at picked_by schedule_id performance_date session_time unit adult_count discount_count eligibility experience refund_enabled refund_before_minutes refund_fee_bps refund_rule_text refund_status refund_id refund_amount channel_name guest_cipher guest_name_masked guest_mobile_masked guest_id_masked'
    ticket_home = 'tenant_id channel_id draft_json published_json revision published_version'
    ticket_guest_access_log = 'id tenant_id order_id operator_id purpose created_at'
    ticket_refund_rule = 'id tenant_id channel_id product_id enabled before_minutes fee_bps note updated_at'
    ticket_refund = 'id tenant_id channel_id channel_name appid order_id identity_id amount fee reason status review_note reviewed_by reviewed_at pay_refund_id simulated_payment error_message created_at completed_at synced_at'
    ticket_refund_log = 'id tenant_id refund_id action operator_id note created_at'
    ticket_pickup_log = 'id tenant_id order_id operator_id created_at'
}
foreach ($key in @($full.Keys)) { $full[$key] = @($full[$key] -split ' ') }
$additions = @('guest_cipher','guest_name_masked','guest_mobile_masked','guest_id_masked','refund_enabled','refund_before_minutes','refund_fee_bps','refund_rule_text','refund_status','refund_id','refund_amount','channel_name','scheduled','area_name','unit','adult_count','discount_count','eligibility','experience','schedule_id','performance_date','session_time','simulated_payment','mobile','country_code','phone_verified_at')
$fixtureState = [pscustomobject]@{Phase='ready';Database='qgq_ticket_dev';User='qgq_fixture';MySqlContainer='fixture-mysql';Password='fixture';Owner='fixture-owner'}
foreach ($scenario in @('legacy','current','new','missing-baseline','wrong-container','wrong-database','shared','wrong-owner')) {
    $columns = @{}
    foreach ($key in $full.Keys) { $columns[$key] = @($full[$key]) }
    if ($scenario -eq 'legacy') {
        $columns.ticket_identity = @($columns.ticket_identity | Where-Object { $_ -notin $additions })
        $columns.ticket_product = @($columns.ticket_product | Where-Object { $_ -notin $additions })
        $columns.ticket_order = @($columns.ticket_order | Where-Object { $_ -notin $additions })
        $columns.Remove('ticket_schedule')
        $columns.Remove('ticket_refund_rule'); $columns.Remove('ticket_refund'); $columns.Remove('ticket_refund_log'); $columns.Remove('ticket_guest_access_log'); $columns.Remove('ticket_home')
    }
    if ($scenario -eq 'new') { $columns.Clear() }
    if ($scenario -eq 'missing-baseline') { $columns.ticket_product = @($columns.ticket_product | Where-Object { $_ -ne 'price' }) }
    $mutations = [Collections.Generic.List[string]]::new()
    $failed=$false
    $failure = $null
    try { $null = & $script -DockerExe 'mock' -Shared:($scenario -in @('shared','wrong-owner')) } catch { $failed=$true; $failure=$_ }
    $shouldFail = $scenario -in @('missing-baseline','wrong-container','wrong-database','wrong-owner')
    if ($failed -ne $shouldFail) { throw "Unexpected outcome for ${scenario}: $failure" }
    if ($shouldFail -and $mutations.Count) { throw "Unsafe mutation in $scenario" }
    if ($scenario -eq 'legacy' -and $mutations.Count -ne 37) { throw 'Expected 31 added columns and six new tables.' }
    if ($scenario -eq 'new' -and $mutations.Count -ne 14) { throw 'Expected fourteen ticket tables.' }
    if ($scenario -in @('current','shared') -and $mutations.Count -ne 0) { throw 'An up-to-date database was changed.' }
    if (($mutations -join "`n") -match '(?im)^\s*(DROP|DELETE|UPDATE|INSERT|REPLACE|TRUNCATE)\b') { throw 'Business data was modified.' }
    Write-Output "PASS: $scenario ticket schema."
    if ($scenario -eq 'legacy') {
        $mutations.Clear()
        $null = & $script -DockerExe 'mock' -Shared:$false
        if ($mutations.Count) { throw 'Repeated upgrade must be a no-op.' }
        Write-Output 'PASS: repeated legacy upgrade makes no changes.'
    }
}
Write-Output '9 ticket schema simulations passed. No real Docker or database was accessed.'
foreach ($scenario in @('local-channel','other-tenant')) {
    $columns=@{}; foreach ($key in $full.Keys) { $columns[$key]=@($full[$key]) }
    $mutations=[Collections.Generic.List[string]]::new()
    $failed=$false
    try { $null=& $script -DockerExe 'mock' -Shared:$false -LocalAppid 'wx0000000000000000' -EnableLocalSimulation } catch { $failed=$true }
    if ($scenario -eq 'local-channel' -and ($failed -or $mutations.Count -ne 1)) {throw 'Local channel setup failed.'}
    if ($scenario -eq 'other-tenant' -and (-not $failed -or $mutations.Count)) {throw 'Another tenant channel was changed.'}
    Write-Output "PASS: $scenario provisioning."
}
