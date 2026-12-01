{{- define "belenios.labels" -}}
"org.mlodzirazem.panel.component": "panel-belenios"
"org.mlodzirazem.panel.layer": "backend"
"app.kubernetes.io/version": {{ .Chart.AppVersion | quote }}
{{- end -}}
