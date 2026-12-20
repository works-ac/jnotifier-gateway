Import-Module "$PSScriptRoot/../helper.psm1" -Force

Write-ClackIntro -Title "CODING WORKS DEPLOYMENT SCRIPT"

$confirmDeploy = Read-ClackSelect -Prompt "Do you really want to deploy the application?" -Options @("Yes", "No") -DefaultIndex 0
if ($confirmDeploy -ne "Yes") {
    Write-ClackOutro -Message "Deployment cancelled." -IsError
    exit 0
}

$secretsPath = "$PSScriptRoot/../secrets.json"
Invoke-TwoFactorAuth -SecretsPath $secretsPath

$credentialPath = "$PSScriptRoot/../../credentials.json"
$dockerUsername = ""
$branch = ""

Write-ClackStep -Message "Logging into docker registry, please wait..."

$loginStatus = docker login | grep "Login Succeeded"
CheckCmdStatus -Msg "Login failed, exiting..."

if ($loginStatus -ne "Login Succeeded") {
    $branch = Read-ClackText -Prompt "Enter the branch name"
}

if (Test-Path -Path $credentialPath) {
    $credentials = Get-Content -Path $credentialPath -Raw | ConvertFrom-Json

    if ($credentials.Branch) {
        Invoke-CaproverDeployInteractive -BranchName "$($credentials.Branch)"
        Write-ClackOutro -Message "App deployed successfully 🚀🚀🚀🚀"
        return
    }

    $newArgsList = Read-BuildArgs -Prompt "Do you want to add other build arguments?"
    if ($newArgsList.Count -gt 0) {
        $joinedNewArgs = $newArgsList -join " "
        if ($credentials.BuildArgs) {
            $credentials.BuildArgs = "$($credentials.BuildArgs) $joinedNewArgs"
        }
        else {
            $credentials.BuildArgs = $joinedNewArgs
        }
        if ($credentials.PSObject.Properties['Host']) {
            $credentials.PSObject.Properties.Remove('Host')
        }
        if ($credentials.PSObject.Properties['AppName']) {
            $credentials.PSObject.Properties.Remove('AppName')
        }
        $data = $credentials | ConvertTo-Json -Depth 10
        Set-Content -Path $credentialPath -Value $data -Encoding UTF8
    }

    Write-ClackStep -Message "Preparing the image..."
    if ($credentials.BuildArgs) {
        Invoke-Expression "docker build $($credentials.BuildArgs) -t $($credentials.ImgName) ."
    }
    else {
        docker build -t $($credentials.ImgName) .
    }
    CheckCmdStatus -Msg "Build failed, exiting..."

    Write-ClackStep -Message "Pushing the image, please wait..."
    docker push $($credentials.ImgName)
    CheckCmdStatus -Msg "Build upload failed, exiting..."

    Invoke-CaproverDeployInteractive -ImageName "$($credentials.ImgName)"
}
else {
    if ($branch -ne "") {
        Invoke-CaproverDeployInteractive -BranchName "$branch"

        $fileContents = @{
            Branch = $branch
        }
        $data = $fileContents | ConvertTo-Json -Depth 10
        Set-Content -Path $credentialPath -Value $data -Encoding UTF8

        Write-ClackOutro -Message "App deployed successfully 🚀🚀🚀🚀"
        return
    }

    Write-ClackStep -Message "Enter your Docker credentials"
    $dockerUsername = Read-ClackText -Prompt "Enter your Docker username"
    $imgName = Read-ClackText -Prompt "Enter your Docker image name (without docker username)"

    $buildArgsList = Read-BuildArgs -Prompt "Do you want to add build arguments?"
    $buildArgs = $buildArgsList -join " "

    Write-ClackStep -Message "Building docker image, please wait..."
    if ($buildArgs) {
        Invoke-Expression "docker build $buildArgs -t `"$dockerUsername/$imgName`" ."
    }
    else {
        docker build -t "$dockerUsername/$imgName" .
    }
    CheckCmdStatus -Msg "Build failed, exiting..."

    Write-ClackStep -Message "Pushing the docker image, please wait..."
    docker push "$dockerUsername/$imgName"
    CheckCmdStatus -Msg "Build upload, exiting..."

    Invoke-CaproverDeployInteractive -ImageName "$dockerUsername/$imgName"

    $fileContents = @{
        ImgName   = "$dockerUsername/$imgName"
        BuildArgs = $buildArgs
    }
    $data = $fileContents | ConvertTo-Json -Depth 10
    Set-Content -Path $credentialPath -Value $data -Encoding UTF8
}

Write-ClackOutro -Message "App deployed successfully 🚀🚀🚀🚀"
