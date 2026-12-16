const fs=require('fs');const m=JSON.parse(fs.readFileSync('../updates/manifest.json'));console.log(m.sha256,m.sha256.length,/^[0-9a-fA-F]{64}$/.test(m.sha256));
