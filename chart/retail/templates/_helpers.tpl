{{- define "retail.name" -}}globalcorp-retail{{- end -}}

{{- define "retail.labels" -}}
app.kubernetes.io/name: {{ include "retail.name" . }}
app.kubernetes.io/instance: {{ .Release.Name }}
app.kubernetes.io/version: {{ .Values.image.tag | quote }}
app.kubernetes.io/part-of: globalcorp
app.kubernetes.io/managed-by: {{ .Release.Service }}
{{- end -}}

{{- define "retail.selectorLabels" -}}
app.kubernetes.io/name: {{ include "retail.name" . }}
app.kubernetes.io/instance: {{ .Release.Name }}
{{- end -}}
